package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.DocumentEvidenceType;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A photo or signature in the office monitor, without its bytes. */
@DeclaredNullability
public record DocumentEvidenceView(UUID id, DocumentEvidenceType evidenceType, String contentType, long sizeBytes,
        @Nullable String originalFilename, OffsetDateTime uploadedAt, @Nullable String uploadedByName) {
}
