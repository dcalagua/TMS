package com.ebim.tms.routing.infrastructure;

import com.ebim.tms.routing.application.RoutingProperties;
import com.ebim.tms.routing.application.port.FallbackRoutingProviderPort;
import com.ebim.tms.routing.domain.GeodesicDistance;
import com.ebim.tms.routing.domain.TravelEstimateRow;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.RoutingPort;
import com.ebim.tms.shared.reference.RoutingSource;
import com.ebim.tms.shared.reference.TravelEstimate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * The routing provider that always answers (migration V38).
 *
 * <p>Estimates a road from the coordinates alone: great-circle distance stretched by
 * {@link GeodesicDistance#ROAD_FACTOR}, divided by a speed chosen from the distance itself. It is
 * the last link in {@code RoutingService}'s chain and the only one that ships, so with no vendor
 * configured every distance in the product comes from here.
 *
 * <p><b>It is an estimate and it says so.</b> Every answer carries
 * {@link RoutingSource#FALLBACK}, which travels through the cache, onto the plan and into the cost
 * breakdown. Nothing downstream can mistake it for a measured road, and "how much of tonight's plan
 * rests on straight lines" is answerable by counting.
 *
 * <p><b>Two speed bands, not one.</b> A 3 km city delivery and a 300 km line-haul do not average
 * the same speed, and assuming they do makes every urban round trip look about an hour shorter than
 * it is - which would then be planned as if it fitted in a shift. Two bands is the least detail
 * that avoids that lie; more bands would imply knowledge of road classes this has no way to obtain.
 *
 * <p>Deterministic apart from {@link #estimate}'s timestamp, which comes from an injected
 * {@link Clock} so a test can pin it.
 */
@Component
public class LocalGeodesicRoutingProvider implements FallbackRoutingProviderPort {

    /** Recorded on every estimate. Deliberately versioned: changing the constants changes the name. */
    public static final String NAME = "LOCAL_GEODESIC_V1";

    private final RoutingProperties properties;
    private final Clock clock;

    public LocalGeodesicRoutingProvider(RoutingProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public String name() {
        return NAME;
    }

    /** Always. It needs nothing but the two points, which is the whole reason it is the fallback. */
    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public Optional<TravelEstimate> estimate(GeoPoint origin, GeoPoint destination) {
        BigDecimal roadKm = GeodesicDistance.estimatedRoadKm(origin, destination);
        // Stamped at the precision the cache keeps, so this answer and the one later read back from
        // tms.travel_estimate carry the same instant - see TravelEstimateRow.STORED_PRECISION.
        return Optional.of(estimateAt(origin, destination,
                OffsetDateTime.now(clock).truncatedTo(TravelEstimateRow.STORED_PRECISION)));
    }

    /**
     * The same estimate stamped with an instant the caller already holds - what a bulk matrix uses
     * so a quarter of a million legs share one timestamp instead of carrying one each (ADR-034 scale
     * addendum: the timestamp was the largest part of a cached-in-memory leg).
     */
    @Override
    public TravelEstimate estimateAt(GeoPoint origin, GeoPoint destination, OffsetDateTime stampedAt) {
        BigDecimal roadKm = GeodesicDistance.estimatedRoadKm(origin, destination);
        return TravelEstimate.computed(roadKm, durationFor(roadKm), NAME, RoutingSource.FALLBACK, stampedAt);
    }

    /** Durations of whole minutes up to a day, shared: a large matrix repeats the same few hundred. */
    private static final Duration[] MINUTES = new Duration[24 * 60 + 1];

    static {
        for (int minute = 0; minute < MINUTES.length; minute++) {
            MINUTES[minute] = Duration.ofMinutes(minute);
        }
    }

    /**
     * The whole table, computed in memory (ADR-010 addendum). Stated rather than inherited so the
     * contract the route optimiser relies on - an N x N in one call, every off-diagonal pair
     * answered - is visible on the class that always serves it when no road service is configured.
     */
    @Override
    public Map<RoutingPort.Leg, TravelEstimate> matrix(List<GeoPoint> origins, List<GeoPoint> destinations) {
        Map<RoutingPort.Leg, TravelEstimate> answers = new LinkedHashMap<>();
        for (GeoPoint origin : origins) {
            if (origin == null) {
                continue;
            }
            for (GeoPoint destination : destinations) {
                if (destination != null && !origin.sameAs(destination)) {
                    estimate(origin, destination)
                            .ifPresent(answer -> answers.put(new RoutingPort.Leg(origin, destination), answer));
                }
            }
        }
        return answers;
    }

    /**
     * Driving time for a distance, at the band's speed, rounded up to the whole minute.
     *
     * <p>Up, not to nearest: a schedule built from times rounded down is a schedule that is
     * systematically optimistic, and the direction of that error is the one that makes a driver
     * late. Zero distance is zero time and skips the arithmetic - a stop is not a minute away from
     * itself.
     */
    Duration durationFor(BigDecimal roadKm) {
        if (roadKm.signum() == 0) {
            return Duration.ZERO;
        }
        int speedKph = roadKm.compareTo(BigDecimal.valueOf(properties.urbanThresholdKm())) <= 0
                ? properties.urbanSpeedKph()
                : properties.averageSpeedKph();
        BigDecimal minutes = roadKm
                .multiply(BigDecimal.valueOf(60))
                .divide(BigDecimal.valueOf(speedKph), 0, RoundingMode.CEILING);
        long whole = minutes.longValueExact();
        return whole >= 0 && whole < MINUTES.length ? MINUTES[(int) whole] : Duration.ofMinutes(whole);
    }
}
