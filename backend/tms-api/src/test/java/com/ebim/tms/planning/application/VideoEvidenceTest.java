package com.ebim.tms.planning.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.storage.EvidenceRejectedException;
import com.ebim.tms.shared.storage.EvidenceStoragePort;
import com.ebim.tms.shared.storage.EvidenceStorageProperties;
import com.ebim.tms.shared.storage.LocalFilesystemEvidenceStorage;
import com.ebim.tms.shared.storage.StoredObject;
import com.ebim.tms.shared.storage.SupabaseEvidenceStorage;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.util.unit.DataSize;

/**
 * V89 (ADR-020 addendum): a video is typed by its magic numbers, never by what the client declared, and
 * held to its own size limit - through the volume store and through the Supabase store alike.
 */
class VideoEvidenceTest {

    private static final UUID COMPANY = UUID.fromString("89898989-0000-4000-8000-000000000001");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-30T10:00:00Z"), ZoneOffset.UTC);

    @TempDir
    Path root;

    private HttpServer server;
    private final Map<String, byte[]> bucket = new ConcurrentHashMap<>();
    private final Map<String, String> bucketTypes = new ConcurrentHashMap<>();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/storage/v1/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            if ("POST".equals(exchange.getRequestMethod())) {
                String key = path.substring("/storage/v1/object/tms-evidence/".length());
                bucket.put(key, exchange.getRequestBody().readAllBytes());
                bucketTypes.put(key, exchange.getRequestHeaders().getFirst("Content-Type"));
                byte[] ok = "{}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, ok.length);
                exchange.getResponseBody().write(ok);
            } else {
                byte[] body = bucket.get(path.substring("/storage/v1/object/authenticated/tms-evidence/".length()));
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    static byte[] mp4(int size) {
        byte[] bytes = new byte[size];
        byte[] head = {0, 0, 0, 0x20, 'f', 't', 'y', 'p', 'i', 's', 'o', 'm', 0, 0, 2, 0};
        System.arraycopy(head, 0, bytes, 0, head.length);
        return bytes;
    }

    static byte[] quicktime() {
        byte[] bytes = mp4(256);
        bytes[8] = 'q';
        bytes[9] = 't';
        bytes[10] = ' ';
        bytes[11] = ' ';
        return bytes;
    }

    static byte[] webm() {
        byte[] bytes = new byte[256];
        byte[] head = {0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, (byte) 0x9F, 0x42, (byte) 0x86, (byte) 0x81, 0x01,
                0x42, (byte) 0x82, (byte) 0x84, 'w', 'e', 'b', 'm'};
        System.arraycopy(head, 0, bytes, 0, head.length);
        return bytes;
    }

    private static EvidenceStorageProperties properties(DataSize maxVideo) {
        return new EvidenceStorageProperties(EvidenceStorageProperties.Mode.LOCAL, null, null, null, null, maxVideo,
                null);
    }

    static Stream<Object[]> videos() {
        return Stream.of(
                new Object[] {"video/mp4", mp4(512), "video/mp4", "mp4"},
                // An iPhone's QuickTime declared as MP4: stored as what it is.
                new Object[] {"video/mp4", quicktime(), "video/quicktime", "mov"},
                new Object[] {"application/octet-stream", webm(), "video/webm", "webm"},
                new Object[] {"video/webm;codecs=vp9", webm(), "video/webm", "webm"});
    }

    @ParameterizedTest
    @MethodSource("videos")
    @DisplayName("the stored type is the one the bytes name, and the stream still starts at byte 0")
    void sniffsTheRealType(String declared, byte[] bytes, String expected, String extension) throws IOException {
        VideoEvidenceGate gate = new VideoEvidenceGate(properties(null));

        EvidenceUpload sniffed = gate.sniffed(new EvidenceUpload(declared, "video.bin", new ByteArrayInputStream(bytes)));

        assertThat(sniffed.contentType()).isEqualTo(expected);
        assertThat(sniffed.content().readAllBytes()).isEqualTo(bytes);

        StoredObject stored = new LocalFilesystemEvidenceStorage(root, CLOCK).store(COMPANY, sniffed.contentType(),
                null, new EvidenceUpload(declared, null, new ByteArrayInputStream(bytes)).content(), gate.maxBytes());
        assertThat(stored.storageKey()).endsWith("." + extension);
    }

    @Test
    @DisplayName("what is not one of the three containers is refused, whatever it was declared as")
    void refusesNonVideos() {
        VideoEvidenceGate gate = new VideoEvidenceGate(properties(null));
        byte[] jpeg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0x10, 'J', 'F', 'I', 'F', 0, 0};
        byte[] heic = mp4(64);
        heic[8] = 'h';
        heic[9] = 'e';
        heic[10] = 'i';
        heic[11] = 'c';
        byte[] matroska = webm();
        matroska[12] = 'm';
        matroska[13] = 'k';
        matroska[14] = 'v';
        matroska[15] = ' ';
        byte[] script = "#!/bin/sh\nrm -rf /\n".getBytes(StandardCharsets.UTF_8);

        for (byte[] bytes : List.of(jpeg, heic, matroska, script, new byte[0])) {
            assertThatThrownBy(() -> gate.sniffed(new EvidenceUpload("video/mp4", null, new ByteArrayInputStream(bytes))))
                    .isInstanceOf(InvalidRequestException.class);
        }
        // Declared as an image: never sniffed, refused at once.
        assertThatThrownBy(() -> gate.sniffed(new EvidenceUpload("image/jpeg", null, new ByteArrayInputStream(mp4(64)))))
                .isInstanceOf(InvalidRequestException.class);
        // A deployment that allows only MP4.
        VideoEvidenceGate mp4Only = new VideoEvidenceGate(new EvidenceStorageProperties(
                EvidenceStorageProperties.Mode.LOCAL, null, null, null, null, null, List.of("video/mp4")));
        assertThatThrownBy(() -> mp4Only.sniffed(new EvidenceUpload("video/webm", null,
                new ByteArrayInputStream(webm())))).isInstanceOf(InvalidRequestException.class);
    }

    @Test
    @DisplayName("the video limit is its own: 30 MB by default, never above the schema's 100 MB, above a photo's")
    void limits() {
        EvidenceStorageProperties defaults = properties(null);
        assertThat(defaults.maxVideoBytes()).isEqualTo(DataSize.ofMegabytes(30).toBytes());
        assertThat(defaults.maxBytes()).isEqualTo(DataSize.ofMegabytes(5).toBytes());
        assertThat(properties(DataSize.ofGigabytes(2)).maxVideoBytes()).isEqualTo(DataSize.ofMegabytes(100).toBytes());
        assertThat(defaults.allowedVideoContentTypes()).containsExactly("video/mp4", "video/webm", "video/quicktime");
    }

    @Test
    @DisplayName("volume store: a video over the video limit is refused and leaves nothing behind")
    void volumeStoreLimit() throws IOException {
        VideoEvidenceGate gate = new VideoEvidenceGate(properties(DataSize.ofKilobytes(1)));
        EvidenceStoragePort store = new LocalFilesystemEvidenceStorage(root, CLOCK);
        EvidenceUpload big = gate.sniffed(new EvidenceUpload("video/mp4", null, new ByteArrayInputStream(mp4(4096))));

        assertThatThrownBy(() -> store.store(COMPANY, big.contentType(), null, big.content(), gate.maxBytes()))
                .isInstanceOf(EvidenceRejectedException.class);
        try (Stream<Path> files = Files.walk(root)) {
            assertThat(files.filter(Files::isRegularFile).toList()).isEmpty();
        }
    }

    @Test
    @DisplayName("Supabase store: a video streams up from a spool file with the sniffed type, and back down whole;"
            + " over the limit nothing is sent")
    void supabaseStore() throws IOException {
        SupabaseEvidenceStorage store = new SupabaseEvidenceStorage(
                URI.create("http://127.0.0.1:" + server.getAddress().getPort()), "service-role-jwt", "tms-evidence",
                Duration.ofSeconds(5), CLOCK, HttpClient.newHttpClient());
        VideoEvidenceGate gate = new VideoEvidenceGate(properties(DataSize.ofMegabytes(2)));
        byte[] video = mp4(1_500_000);
        Arrays.fill(video, 16, video.length, (byte) 7);

        EvidenceUpload sniffed = gate.sniffed(new EvidenceUpload("video/mp4", "entrega.mp4",
                new ByteArrayInputStream(video)));
        StoredObject stored = store.store(COMPANY, sniffed.contentType(), sniffed.fileName(), sniffed.content(),
                gate.maxBytes());

        assertThat(stored.storageKey()).endsWith(".mp4");
        assertThat(stored.sizeBytes()).isEqualTo(video.length);
        assertThat(bucket.get(stored.storageKey())).isEqualTo(video);
        assertThat(bucketTypes.get(stored.storageKey())).isEqualTo("video/mp4");
        try (InputStream back = store.open(COMPANY, stored.storageKey()).stream()) {
            assertThat(back.readAllBytes()).isEqualTo(video);
        }

        VideoEvidenceGate small = new VideoEvidenceGate(properties(DataSize.ofKilobytes(1)));
        EvidenceUpload big = small.sniffed(new EvidenceUpload("video/mp4", null, new ByteArrayInputStream(mp4(4096))));
        int before = bucket.size();
        assertThatThrownBy(() -> store.store(COMPANY, big.contentType(), null, big.content(), small.maxBytes()))
                .isInstanceOf(EvidenceRejectedException.class);
        assertThat(bucket).hasSize(before);
    }
}
