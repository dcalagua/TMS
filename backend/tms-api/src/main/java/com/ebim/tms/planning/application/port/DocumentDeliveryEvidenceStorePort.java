package com.ebim.tms.planning.application.port;

import com.ebim.tms.planning.domain.DocumentDeliveryEvidence;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where document deliveries' evidence records are kept ({@code tms.document_delivery_evidence}).
 * Implemented in {@code infrastructure} over the JPA repository; the method names are the repository's on
 * purpose, so the query each one runs is obvious from the call site.
 */
public interface DocumentDeliveryEvidenceStorePort {

    List<DocumentDeliveryEvidence> findByCompanyIdAndDocumentDeliveryIdInOrderByUploadedAtAsc(UUID companyId,
            Collection<UUID> documentDeliveryIds);

    Optional<DocumentDeliveryEvidence> findByIdAndCompanyIdAndDocumentDeliveryId(UUID id, UUID companyId,
            UUID documentDeliveryId);

    void flush();

    DocumentDeliveryEvidence save(DocumentDeliveryEvidence entity);
}
