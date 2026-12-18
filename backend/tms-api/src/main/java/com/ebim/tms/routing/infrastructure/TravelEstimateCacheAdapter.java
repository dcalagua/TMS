package com.ebim.tms.routing.infrastructure;

import com.ebim.tms.routing.application.port.TravelEstimateCachePort;
import com.ebim.tms.routing.domain.TravelEstimateRow;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * {@link TravelEstimateCachePort} over Spring Data. A pass-through on purpose: the query, the flush
 * and the exception translation are the repository's, so the cache behaves exactly as it did when
 * {@code RoutingService} called the repository itself; what changed is only that the application
 * now sees an interface of its own (J-02).
 */
@Component
public class TravelEstimateCacheAdapter implements TravelEstimateCachePort {

    private final TravelEstimateRepository rows;

    public TravelEstimateCacheAdapter(TravelEstimateRepository rows) {
        this.rows = rows;
    }

    @Override
    public Optional<TravelEstimateRow> findLeg(UUID companyId, String provider, BigDecimal originLat,
            BigDecimal originLon, BigDecimal destinationLat, BigDecimal destinationLon) {
        return rows.findLeg(companyId, provider, originLat, originLon, destinationLat, destinationLon);
    }

    @Override
    public TravelEstimateRow saveAndFlush(TravelEstimateRow row) {
        return rows.saveAndFlush(row);
    }

    @Override
    public int deleteExpired(OffsetDateTime before) {
        return rows.deleteExpired(before);
    }
}
