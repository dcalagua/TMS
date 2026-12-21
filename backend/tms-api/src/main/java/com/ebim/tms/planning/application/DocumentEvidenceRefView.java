package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.DocumentEvidenceType;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.time.OffsetDateTime;
import java.util.UUID;

/** A photo or signature behind a document report, without its bytes. */
@DeclaredNullability
public record DocumentEvidenceRefView(UUID id, DocumentEvidenceType evidenceType, String contentType,
        OffsetDateTime uploadedAt) {
}
