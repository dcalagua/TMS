package com.ebim.tms.routing.application.port;

import com.ebim.tms.routing.domain.TravelEstimateRow;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * The leg-by-leg side of {@code tms.travel_estimate} (V38): one cached row read, written or purged
 * at a time. Implemented in {@code infrastructure} over the JPA repository.
 *
 * <p>The bulk side - a whole matrix read and written in a few statements - is
 * {@link TravelEstimateBulkCachePort}. They are two ports because they are two paths with different
 * guarantees: this one goes through the persistence context and surfaces a lost insert race as the
 * caller's exception, the bulk one upserts and never races.
 */
public interface TravelEstimateCachePort {

    /** The cached row for one leg under one provider, fresh or not; empty when none was ever stored. */
    Optional<TravelEstimateRow> findLeg(UUID companyId, String provider, BigDecimal originLat, BigDecimal originLon,
            BigDecimal destinationLat, BigDecimal destinationLon);

    /**
     * Inserts or refreshes {@code row} and flushes at once, so a unique-key race with another
     * instance surfaces here - as Spring's {@code DataIntegrityViolationException} - and not at
     * commit, where the caller could no longer absorb it.
     */
    TravelEstimateRow saveAndFlush(TravelEstimateRow row);

    /** Deletes every row that expired before {@code before}; answers how many went. */
    int deleteExpired(OffsetDateTime before);
}
