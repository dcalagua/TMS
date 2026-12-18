package com.ebim.tms.planning.application.port;

import com.ebim.tms.planning.domain.DeliveryEvidence;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where proof-of-delivery evidence records are kept ({@code tms.delivery_evidence}). Implemented in {@code
 * infrastructure} over the JPA repository; the method names are the repository's on purpose, so the query
 * each one runs is obvious from the call site.
 */
public interface DeliveryEvidenceStorePort {

    /**
     * Every artefact of a set of deliveries, oldest first - one query for a whole trip's evidence
     * rather than one per delivery.
     */
    List<DeliveryEvidence> findByCompanyIdAndOrderDeliveryIdInOrderByUploadedAtAsc(UUID companyId,
            Collection<UUID> orderDeliveryIds);

    /** The one artefact a download addresses, scoped so another tenant's id simply does not exist. */
    Optional<DeliveryEvidence> findByIdAndCompanyId(UUID id, UUID companyId);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    DeliveryEvidence saveAndFlush(DeliveryEvidence entity);
}
