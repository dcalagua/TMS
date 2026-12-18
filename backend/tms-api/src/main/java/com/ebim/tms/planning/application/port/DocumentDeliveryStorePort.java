package com.ebim.tms.planning.application.port;

import com.ebim.tms.planning.domain.DocumentDelivery;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where trips' document deliveries are kept ({@code tms.document_delivery}). Implemented in {@code
 * infrastructure} over the JPA repository; the method names are the repository's on purpose, so the query
 * each one runs is obvious from the call site.
 */
public interface DocumentDeliveryStorePort {

    List<DocumentDelivery> findByCompanyIdAndTripIdOrderByDocumentTypeAscDocumentNumberAsc(UUID companyId,
            UUID tripId);

    Optional<DocumentDelivery> findByIdAndCompanyId(UUID id, UUID companyId);

    /** Under a row lock: a report and the office's return confirmation must not interleave. */
    Optional<DocumentDelivery> findForUpdate(UUID id, UUID companyId);

    Optional<DocumentDelivery> findForUpdate(UUID companyId, UUID tripId, UUID documentId);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    DocumentDelivery saveAndFlush(DocumentDelivery entity);
}
