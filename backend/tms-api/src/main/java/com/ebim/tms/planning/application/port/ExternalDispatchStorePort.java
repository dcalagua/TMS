package com.ebim.tms.planning.application.port;

import com.ebim.tms.planning.domain.ExternalDispatch;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where warehouse systems' dispatches (ADR-013) are kept ({@code tms.external_dispatch}). Implemented in
 * {@code infrastructure} over the JPA repository; the method names are the repository's on purpose, so the
 * query each one runs is obvious from the call site.
 */
public interface ExternalDispatchStorePort {

    /** The document's business identity (ADR-013 section 6). */
    Optional<ExternalDispatch> findByCompanyIdAndSourceSystemAndDispatchReferenceAndRevision(UUID companyId,
            String sourceSystem, String dispatchReference, int revision);

    /** The current (not superseded) revision of a document, if any. */
    Optional<ExternalDispatch> findByCompanyIdAndSourceSystemAndDispatchReferenceAndSupersededAtIsNull(UUID companyId,
            String sourceSystem, String dispatchReference);

    /** Every document received for one trip, newest first, superseded revisions included. */
    List<ExternalDispatch> findByCompanyIdAndTripIdOrderByReceivedAtDesc(UUID companyId, UUID tripId);

    Optional<ExternalDispatch> findByIdAndCompanyId(UUID id, UUID companyId);

    /** The current documents of a set of trips, for a board: one query, not one per trip. */
    List<ExternalDispatch> findCurrentByTripIds(UUID companyId, Collection<UUID> tripIds);

    /** Current documents that matched no trip, newest first - the Control Tower's unmatched panel. */
    List<ExternalDispatch> findCurrentUnmatchedSince(UUID companyId, java.time.OffsetDateTime since);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    ExternalDispatch saveAndFlush(ExternalDispatch entity);
}
