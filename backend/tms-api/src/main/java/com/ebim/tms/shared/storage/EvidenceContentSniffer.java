package com.ebim.tms.shared.storage;

import java.io.IOException;
import java.io.InputStream;
import java.io.PushbackInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * What a file really is, read from its first bytes (V88, ADR-020 addendum).
 *
 * <p>A video is the one evidence type whose declared {@code Content-Type} is not trusted at all: a phone
 * may call a QuickTime file {@code video/mp4}, a browser may send {@code application/octet-stream}, and a
 * client that wants to park an executable in the store may call it anything. So the type that is stored
 * and served back is the one these magic numbers name, and a file they do not recognise as one of the
 * three containers is refused. Images and PDFs keep the declared-type allow-list of ADR-006 for now.
 *
 * <ul>
 *   <li><b>MP4 / QuickTime</b> (ISO base media): bytes 4-7 are {@code ftyp}; the major brand at 8-11
 *       tells them apart - {@code qt  } is QuickTime, a HEIF brand ({@code heic}, {@code mif1}...) is a
 *       still image and not a video, anything else is MP4. Older QuickTime files open on a
 *       {@code moov}, {@code mdat}, {@code wide} or {@code free} atom instead.</li>
 *   <li><b>WebM</b>: the EBML magic {@code 1A 45 DF A3} with the DocType {@code webm} in the header.
 *       A Matroska file that is not WebM is not accepted.</li>
 * </ul>
 *
 * <p>The sniff reads at most {@value #HEAD_BYTES} bytes and pushes them back, so the store still receives
 * the whole stream and nothing is buffered beyond that.
 */
public final class EvidenceContentSniffer {

    public static final String MP4 = "video/mp4";
    public static final String WEBM = "video/webm";
    public static final String QUICKTIME = "video/quicktime";

    /** Enough for the ftyp box and for an EBML header's DocType. */
    static final int HEAD_BYTES = 64;

    private static final String[] HEIF_BRANDS = {"heic", "heix", "hevc", "hevx", "heim", "heis", "mif1", "msf1", "avif"};
    private static final String[] QUICKTIME_ATOMS = {"moov", "mdat", "wide", "free", "skip", "pnot"};

    private EvidenceContentSniffer() {
    }

    /** A stream whose first bytes have been read and put back, and the video type they named, if any. */
    public record Sniffed(Optional<String> videoContentType, InputStream content) {
    }

    /** Reads the head of {@code content}, names it, and returns a stream that still starts at byte 0. */
    public static Sniffed sniffVideo(InputStream content) throws IOException {
        PushbackInputStream pushback = new PushbackInputStream(content, HEAD_BYTES);
        byte[] head = new byte[HEAD_BYTES];
        int length = 0;
        while (length < HEAD_BYTES) {
            int read = pushback.read(head, length, HEAD_BYTES - length);
            if (read < 0) {
                break;
            }
            length += read;
        }
        if (length > 0) {
            pushback.unread(head, 0, length);
        }
        return new Sniffed(videoTypeOf(head, length), pushback);
    }

    /** The video container named by {@code head}, or empty when it is not one of the three. */
    static Optional<String> videoTypeOf(byte[] head, int length) {
        if (length >= 12 && ascii(head, 4, 4).equals("ftyp")) {
            String brand = ascii(head, 8, 4);
            if (brand.equals("qt  ")) {
                return Optional.of(QUICKTIME);
            }
            for (String heif : HEIF_BRANDS) {
                if (brand.equals(heif)) {
                    return Optional.empty();
                }
            }
            return Optional.of(MP4);
        }
        if (length >= 8) {
            String atom = ascii(head, 4, 4);
            for (String quicktime : QUICKTIME_ATOMS) {
                if (atom.equals(quicktime)) {
                    return Optional.of(QUICKTIME);
                }
            }
        }
        if (length >= 4 && (head[0] & 0xFF) == 0x1A && (head[1] & 0xFF) == 0x45 && (head[2] & 0xFF) == 0xDF
                && (head[3] & 0xFF) == 0xA3) {
            return new String(head, 0, length, StandardCharsets.ISO_8859_1).contains("webm")
                    ? Optional.of(WEBM) : Optional.empty();
        }
        return Optional.empty();
    }

    private static String ascii(byte[] bytes, int offset, int length) {
        return new String(bytes, offset, length, StandardCharsets.ISO_8859_1);
    }
}
