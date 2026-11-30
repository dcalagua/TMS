package com.ebim.tms.shared.storage;

import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * {@link EvidenceStoragePort} over a private Supabase Storage bucket (ADR-020).
 *
 * <p><b>Only the backend talks to the bucket.</b> It authenticates with the project's service key,
 * which bypasses Storage's row level security; the bucket is private and {@code storage.objects}
 * carries no policy, so no browser key - anon or a user's JWT - can read or list anything in it.
 * Bytes still reach a person only through the API, after the company, carrier and permission checks
 * of the caller. There is no signed or public URL, as ADR-006 requires.
 *
 * <p><b>Same keys as the volume.</b> {@link EvidenceKeys} generates them, so moving evidence between
 * stores is a copy and no database row changes. A key of another company is refused before any
 * request leaves the process.
 *
 * <p><b>Size, checksum and type are computed here</b>, from the bytes read, before the upload: the
 * file is spooled to a private temporary file up to the caller's ceiling (5 MB for a photo, 30 MB for
 * a video by default - V89), which is what lets an oversized upload be refused without sending it,
 * and the checksum be the one of the bytes actually stored. Since V89 nothing is held whole in memory:
 * the upload streams from that file and a download streams from the response. The bucket's own size
 * and type limits are a second line.
 *
 * <p><b>Errors.</b> Storage answers failures with an HTTP error and a JSON body whose
 * {@code statusCode} carries the real meaning (409 duplicate, 404 missing, 415 type). A missing
 * object is a fault, exactly as {@link LocalFilesystemEvidenceStorage} reports it: the row exists, so
 * the evidence existed, and "not found" would read as "it never did".
 */
public class SupabaseEvidenceStorage implements EvidenceStoragePort {

    private static final Pattern STATUS_CODE = Pattern.compile("\"statusCode\"\\s*:\\s*\"?(\\d{3})");
    private static final int READ_BUFFER_BYTES = 8192;

    private final URI storageBase;
    private final String serviceKey;
    private final String bucket;
    private final Duration timeout;
    private final Clock clock;
    private final HttpClient http;

    /**
     * @param projectUrl the project's URL, e.g. {@code https://<ref>.supabase.co}
     * @param serviceKey the project's {@code service_role} key (a JWT): Storage refuses keys that
     *     are not JWTs
     */
    public SupabaseEvidenceStorage(URI projectUrl, String serviceKey, String bucket, Duration timeout, Clock clock,
            HttpClient http) {
        String base = projectUrl.toString().replaceAll("/+$", "");
        this.storageBase = URI.create(base + "/storage/v1/");
        this.serviceKey = serviceKey;
        this.bucket = bucket;
        this.timeout = timeout;
        this.clock = clock;
        this.http = http;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }

    @Override
    public StoredObject store(UUID companyId, String contentType, String originalFilename, InputStream content,
            long maxBytes) {
        Path spool = spool(content, maxBytes);
        try {
            return upload(companyId, contentType, spool);
        } finally {
            deleteQuietly(spool);
        }
    }

    private StoredObject upload(UUID companyId, String contentType, Path spool) {
        long size;
        String checksum;
        try {
            size = Files.size(spool);
            checksum = checksumOf(spool);
        } catch (IOException unreadable) {
            throw new EvidenceStorageException("Could not read the spooled evidence", unreadable);
        }
        String key = EvidenceKeys.newKey(companyId, contentType, clock);

        HttpRequest request;
        try {
            request = authorized(HttpRequest.newBuilder(objectUri("object/", key)))
                    .header("Content-Type", contentType)
                    // Never overwrite: the key is new, so an existing object would be a collision to report.
                    .header("x-upsert", "false")
                    .POST(HttpRequest.BodyPublishers.ofFile(spool))
                    .build();
        } catch (FileNotFoundException vanished) {
            throw new EvidenceStorageException("The spooled evidence vanished before the upload", vanished);
        }
        HttpResponse<byte[]> response = send(request, "store evidence for company " + companyId);
        if (!isSuccess(response.statusCode())) {
            int status = storageStatus(response);
            if (status == 415) {
                throw new EvidenceRejectedException("The evidence store does not accept files of type " + contentType + ".");
            }
            if (status == 413) {
                throw new EvidenceRejectedException("The file is larger than the evidence store accepts.");
            }
            throw new EvidenceStorageException("Supabase Storage refused to store evidence for company " + companyId
                    + " (status " + status + ")");
        }
        return new StoredObject(key, size, checksum);
    }

    @Override
    public StoredObjectContent open(UUID companyId, String storageKey) {
        EvidenceKeys.requireOwned(companyId, storageKey);
        HttpRequest request = authorized(HttpRequest.newBuilder(objectUri("object/authenticated/", storageKey)))
                .GET()
                .build();
        HttpResponse<InputStream> response = sendStreaming(request, "read evidence object " + storageKey);
        if (!isSuccess(response.statusCode())) {
            int status;
            try (InputStream error = response.body()) {
                status = storageStatus(response.statusCode(), error.readNBytes(4096));
            } catch (IOException unreadable) {
                status = response.statusCode();
            }
            if (status == 404) {
                throw new EvidenceStorageException("Evidence object " + storageKey + " is missing from the store");
            }
            throw new EvidenceStorageException("Supabase Storage refused to read evidence object " + storageKey
                    + " (status " + status + ")");
        }
        OptionalLong declared = response.headers().firstValueAsLong("Content-Length");
        if (declared.isPresent()) {
            // Streamed: a 30 MB video goes from the bucket to the caller without sitting in the heap.
            return new StoredObjectContent(declared.getAsLong(), response.body());
        }
        // A chunked answer declares no length, and the download needs one: read it, as before V89.
        try (InputStream body = response.body()) {
            byte[] bytes = body.readAllBytes();
            return new StoredObjectContent(bytes.length, new ByteArrayInputStream(bytes));
        } catch (IOException unreadable) {
            throw new EvidenceStorageException("Could not read evidence object " + storageKey, unreadable);
        }
    }

    private HttpResponse<InputStream> sendStreaming(HttpRequest request, String what) {
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (IOException failed) {
            throw new EvidenceStorageException("Could not reach Supabase Storage to " + what, failed);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new EvidenceStorageException("Interrupted while trying to " + what, interrupted);
        }
    }

    private URI objectUri(String route, String key) {
        // Keys are [0-9a-f-/.] only (EvidenceKeys), so nothing in them needs escaping.
        return storageBase.resolve(route + bucket + "/" + key);
    }

    /** Both headers: the gateway reads {@code apikey}, Storage reads the bearer JWT. */
    private HttpRequest.Builder authorized(HttpRequest.Builder builder) {
        return builder.timeout(timeout)
                .header("apikey", serviceKey)
                .header("Authorization", "Bearer " + serviceKey);
    }

    private HttpResponse<byte[]> send(HttpRequest request, String what) {
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException failed) {
            throw new EvidenceStorageException("Could not reach Supabase Storage to " + what, failed);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new EvidenceStorageException("Interrupted while trying to " + what, interrupted);
        }
    }

    private static boolean isSuccess(int status) {
        return status >= 200 && status < 300;
    }

    /** The status Storage means, which its JSON body carries; the HTTP status when the body says nothing. */
    static int storageStatus(HttpResponse<byte[]> response) {
        return storageStatus(response.statusCode(), response.body());
    }

    static int storageStatus(int httpStatus, byte[] body) {
        if (body != null && body.length > 0) {
            Matcher matcher = STATUS_CODE.matcher(new String(body, StandardCharsets.UTF_8));
            if (matcher.find()) {
                return Integer.parseInt(matcher.group(1));
            }
        }
        return httpStatus;
    }

    /**
     * Copies at most {@code maxBytes} to a temporary file and returns it. One byte over the ceiling
     * stops the copy and deletes the file, so an oversized upload is never sent.
     */
    private static Path spool(InputStream source, long maxBytes) {
        Path spool;
        try {
            spool = Files.createTempFile("tms-evidence-", ".part");
        } catch (IOException failed) {
            throw new EvidenceStorageException("Could not spool the uploaded evidence", failed);
        }
        byte[] chunk = new byte[READ_BUFFER_BYTES];
        long total = 0;
        try (InputStream in = source; OutputStream out = Files.newOutputStream(spool)) {
            int read;
            while ((read = in.read(chunk)) != -1) {
                total += read;
                if (total > maxBytes) {
                    throw new EvidenceRejectedException(
                            "The file is larger than the " + maxBytes + " byte limit for delivery evidence.");
                }
                out.write(chunk, 0, read);
            }
        } catch (EvidenceRejectedException rejected) {
            deleteQuietly(spool);
            throw rejected;
        } catch (IOException unreadable) {
            deleteQuietly(spool);
            throw new EvidenceStorageException("Could not read the uploaded evidence", unreadable);
        }
        if (total == 0) {
            deleteQuietly(spool);
            throw new EvidenceRejectedException("The file is empty.");
        }
        return spool;
    }

    private static String checksumOf(Path file) throws IOException {
        MessageDigest digest = sha256();
        byte[] chunk = new byte[READ_BUFFER_BYTES];
        try (InputStream in = Files.newInputStream(file)) {
            int read;
            while ((read = in.read(chunk)) != -1) {
                digest.update(chunk, 0, read);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // The temporary directory is swept by the OS; the real outcome is what the caller reports.
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new EvidenceStorageException("SHA-256 is unavailable in this JVM", impossible);
        }
    }
}
