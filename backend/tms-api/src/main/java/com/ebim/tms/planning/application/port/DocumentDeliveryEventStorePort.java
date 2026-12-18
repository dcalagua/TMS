package com.ebim.tms.planning.application.port;

import com.ebim.tms.planning.domain.DocumentDeliveryEvent;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where document deliveries' events are kept ({@code tms.document_delivery_event}). Implemented in {@code
 * infrastructure} over the JPA repository; the method names are the repository's on purpose, so the query
 * each one runs is obvious from the call site.
 */
public interface DocumentDeliveryEventStorePort {

    /** ADR-018 section 5: a retried portal request is found by who sent it and the key they sent. */
    Optional<DocumentDeliveryEvent> findByCompanyIdAndActorIdAndIdempotencyKey(UUID companyId, UUID actorId,
            String idempotencyKey);

    List<DocumentDeliveryEvent> findByCompanyIdAndDocumentDeliveryIdOrderByRecordedAtAsc(UUID companyId,
            UUID documentDeliveryId);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    DocumentDeliveryEvent saveAndFlush(DocumentDeliveryEvent entity);
}
