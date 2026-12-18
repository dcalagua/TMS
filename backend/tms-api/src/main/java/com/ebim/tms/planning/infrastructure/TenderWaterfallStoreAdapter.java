package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.application.port.TenderWaterfallStorePort;
import com.ebim.tms.planning.domain.TenderWaterfall;
import com.ebim.tms.planning.domain.WaterfallStatus;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link TenderWaterfallStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class TenderWaterfallStoreAdapter implements TenderWaterfallStorePort {

    private final TenderWaterfallRepository waterfalls;

    public TenderWaterfallStoreAdapter(TenderWaterfallRepository waterfalls) {
        this.waterfalls = waterfalls;
    }

    @Override
    public Optional<TenderWaterfall> findByCompanyIdAndTripIdAndStatus(UUID companyId, UUID tripId,
            WaterfallStatus status) {
        return waterfalls.findByCompanyIdAndTripIdAndStatus(companyId, tripId, status);
    }

    @Override
    public List<TenderWaterfall> findByCompanyIdAndTripIdOrderByStartedAtDesc(UUID companyId, UUID tripId) {
        return waterfalls.findByCompanyIdAndTripIdOrderByStartedAtDesc(companyId, tripId);
    }

    @Override
    public List<UUID> findCompaniesWithDueWaterfalls(OffsetDateTime now) {
        return waterfalls.findCompaniesWithDueWaterfalls(now);
    }

    @Override
    public List<UUID> findDueTripIds(UUID companyId, OffsetDateTime now, int limit) {
        return waterfalls.findDueTripIds(companyId, now, limit);
    }

    @Override
    public List<UUID> lockTripIfFree(UUID tripId, UUID companyId) {
        return waterfalls.lockTripIfFree(tripId, companyId);
    }

    @Override
    public TenderWaterfall saveAndFlush(TenderWaterfall entity) {
        return waterfalls.saveAndFlush(entity);
    }
}
