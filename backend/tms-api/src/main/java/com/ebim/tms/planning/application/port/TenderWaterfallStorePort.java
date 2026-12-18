package com.ebim.tms.planning.application.port;

import com.ebim.tms.planning.domain.TenderWaterfall;
import com.ebim.tms.planning.domain.WaterfallStatus;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where tender waterfalls are kept ({@code tms.tender_waterfall}). Implemented in {@code infrastructure}
 * over the JPA repository; the method names are the repository's on purpose, so the query each one runs is
 * obvious from the call site.
 */
public interface TenderWaterfallStorePort {

    Optional<TenderWaterfall> findByCompanyIdAndTripIdAndStatus(UUID companyId, UUID tripId,
            WaterfallStatus status);

    List<TenderWaterfall> findByCompanyIdAndTripIdOrderByStartedAtDesc(UUID companyId, UUID tripId);

    List<UUID> findCompaniesWithDueWaterfalls(OffsetDateTime now);

    List<UUID> findDueTripIds(UUID companyId, OffsetDateTime now, int limit);

    /**
     * Takes the shipment's row lock - the one every tender and waterfall mutation serialises on - or
     * returns nothing at once when another transaction holds it. {@code SKIP LOCKED} is what lets two
     * nodes sweep side by side: the second passes over the shipment the first is advancing instead of
     * waiting for it and then finding nothing left to do.
     */
    List<UUID> lockTripIfFree(UUID tripId, UUID companyId);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    TenderWaterfall saveAndFlush(TenderWaterfall entity);
}
