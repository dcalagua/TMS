package com.ebim.tms.intelligence.application.delayrisk;

import com.ebim.tms.intelligence.application.delayrisk.DelayRiskViews.TripRisk;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskViews.TripsView;
import com.ebim.tms.shared.cache.TenantReadCache;
import com.ebim.tms.shared.security.CompanyScope;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * The day's delay risk held for a few seconds per tenant scope (workstream E2,
 * {@code docs/performance/SCALE_10K_2026-12.md} section 4.4).
 *
 * <p>The live map polls it every minute for every dispatcher, and the trip workspace asks for one
 * trip of the same day. Each answer used to score every open stop of the day again - about 10,000
 * at the scale target - and walk the live fleet. Now the whole day is scored once per
 * {@code tms.performance.read-cache.delay-risk-ttl} (15 s) and each request takes the part it asked
 * for ({@code tripId}, {@code stops=false}) from that one scoring. A refit of the model drops the
 * company's entries at once ({@link #evictCompany}).
 */
@Service
public class CachedDelayRisk {

    private static final int MAX_ENTRIES = 1_000;

    private final DelayRiskService delayRiskService;
    private final TenantReadCache<TripsView> days;

    public CachedDelayRisk(DelayRiskService delayRiskService, Clock clock,
            @Value("${tms.performance.read-cache.delay-risk-ttl:15s}") Duration ttl) {
        this.delayRiskService = delayRiskService;
        this.days = new TenantReadCache<>(ttl, MAX_ENTRIES, clock);
    }

    public TripsView trips(CompanyScope scope, LocalDate date, UUID tripId, boolean includeStops) {
        if (!days.enabled()) {
            return delayRiskService.trips(scope, date, tripId, includeStops);
        }
        LocalDate day = date != null ? date : scope.today();
        TripsView whole = days.get(scope, day + "|" + scope.today(), () -> delayRiskService.trips(scope, date));
        if (tripId == null && includeStops) {
            return whole;
        }
        List<TripRisk> trips = whole.trips().stream()
                .filter(trip -> tripId == null || tripId.equals(trip.tripId()))
                .map(trip -> includeStops ? trip : trip.withoutStops())
                .toList();
        return new TripsView(whole.date(), whole.generatedAt(), whole.model(), trips);
    }

    /** After a refit: the next read scores with the new model. */
    public void evictCompany(UUID companyId) {
        days.evictCompany(companyId);
    }
}
