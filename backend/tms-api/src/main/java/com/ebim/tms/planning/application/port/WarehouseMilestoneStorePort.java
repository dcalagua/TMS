package com.ebim.tms.planning.application.port;

import com.ebim.tms.planning.domain.WarehouseMilestone;
import java.util.List;
import java.util.UUID;

/**
 * Where warehouse milestones (ADR-013) are kept ({@code tms.warehouse_milestone}). Implemented in {@code
 * infrastructure} over the JPA repository; the method names are the repository's on purpose, so the query
 * each one runs is obvious from the call site.
 */
public interface WarehouseMilestoneStorePort {

    boolean existsByCompanyIdAndSourceSystemAndEventId(UUID companyId, String sourceSystem, String eventId);

    List<WarehouseMilestone> findByCompanyIdAndTripIdOrderByOccurredAtAsc(UUID companyId, UUID tripId);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    WarehouseMilestone saveAndFlush(WarehouseMilestone entity);
}
