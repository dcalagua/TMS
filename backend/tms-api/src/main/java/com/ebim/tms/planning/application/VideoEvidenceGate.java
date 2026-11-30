package com.ebim.tms.planning.application;

import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.storage.EvidenceContentSniffer;
import com.ebim.tms.shared.storage.EvidenceStorageProperties;
import java.io.IOException;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * The one door a video goes through before it reaches the evidence store (V88, ADR-020 addendum).
 *
 * <ol>
 *   <li>The declared type is only a hint: it must be a {@code video/*}, or the browser's
 *       {@code application/octet-stream}, or absent. An image declared as an image never gets here.</li>
 *   <li>The real type is sniffed from the first bytes ({@link EvidenceContentSniffer}) and must be one
 *       of {@code tms.storage.evidence.allowed-video-content-types}. That sniffed type is what is
 *       stored, served back and recorded - never the declared one.</li>
 *   <li>The size is {@code tms.storage.evidence.max-video-size} (30 MB by default), enforced by the
 *       store while it writes. A duration is not enforceable without decoding the file; the size is
 *       the limit.</li>
 * </ol>
 *
 * <p>Reads at most 64 bytes; the stream handed back still starts at byte 0 and is streamed to the store.
 */
@Component
public class VideoEvidenceGate {

    private final EvidenceStorageProperties properties;

    public VideoEvidenceGate(EvidenceStorageProperties properties) {
        this.properties = properties;
    }

    /** @return the same upload, typed with what its bytes are, ready to store */
    public EvidenceUpload sniffed(EvidenceUpload upload) {
        if (upload == null || upload.content() == null) {
            throw new InvalidRequestException("A video file is required.");
        }
        String declared = upload.contentType() == null ? ""
                : upload.contentType().split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        if (!declared.isEmpty() && !declared.startsWith("video/") && !"application/octet-stream".equals(declared)) {
            throw new InvalidRequestException("A video must be an MP4, WebM or MOV file.");
        }
        EvidenceContentSniffer.Sniffed sniffed;
        try {
            sniffed = EvidenceContentSniffer.sniffVideo(upload.content());
        } catch (IOException unreadable) {
            throw new InvalidRequestException("The uploaded video could not be read. Try uploading it again.");
        }
        Optional<String> type = sniffed.videoContentType().filter(properties::allowsVideo);
        if (type.isEmpty()) {
            throw new InvalidRequestException("The file is not a video this system accepts ("
                    + String.join(", ", properties.allowedVideoContentTypes()) + ").");
        }
        return new EvidenceUpload(type.get(), upload.fileName(), sniffed.content());
    }

    public long maxBytes() {
        return properties.maxVideoBytes();
    }
}
