package com.ebim.tms.planning.application;

import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.RoutingPort;
import com.ebim.tms.shared.reference.TravelEstimate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Every leg a planning day could need, resolved once and handed to the engines as data (JOB 05,
 * ADR-034 scale addendum). Shared by automatic planning, the engine comparison and the fleet
 * simulator, so the three cannot measure the same day differently.
 *
 * <p><b>A day is never planned without distances because it is large.</b> Routing used to answer a
 * matrix over its budget in part, and a partial matrix had to be discarded - an absent leg reads as
 * zero kilometres, so an engine would have sequenced towards exactly the stops nobody measured - so
 * any day of more than about fifty located places was planned with no distances at all, silently.
 * Routing now answers every leg (beyond its budget with the local estimate), and should any leg
 * still be missing this fills it with {@link RoutingPort#quickEstimate} - the same geodesic estimate,
 * uncached, marked {@code FALLBACK} - and says so in the log. The proposal's
 * {@code distanceEstimated} flag then tells the planner the figures are estimates, which is the
 * honest version of what used to be a silent zero.
 */
@Component
public class PlanningTravelResolver {

    private static final Logger log = LoggerFactory.getLogger(PlanningTravelResolver.class);

    /** The provider name of the zero leg between two places on the same point. */
    static final String CO_LOCATED = "co-located";

    private final RoutingPort routingPort;

    public PlanningTravelResolver(RoutingPort routingPort) {
        this.routingPort = routingPort;
    }

    /**
     * Every ordered pair of {@code placeIds} that has coordinates in {@code places}. Places without
     * coordinates are absent, which every engine already treats as "unknown".
     */
    public TravelMatrix resolve(UUID companyId, List<UUID> placeIds, Map<UUID, MasterReference> places) {
        // Several places may share one point - the stalls of a market, the shops of a mall. The
        // router is asked about each point once, and every place on it gets that point's legs:
        // leaving the second stall out of the matrix made it zero km from everywhere (an unknown
        // leg reads as zero), so the engine scattered a market's stalls across trucks for free.
        Map<GeoPoint, List<UUID>> idsByPoint = new LinkedHashMap<>();
        for (UUID id : placeIds.stream().distinct().toList()) {
            MasterReference place = places.get(id);
            // Keyed on the value, not the scale: -12.10 and -12.1 are one point.
            GeoPoint point = place == null || place.latitude() == null || place.longitude() == null ? null
                    : GeoPoint.of(place.latitude().stripTrailingZeros(), place.longitude().stripTrailingZeros());
            if (point != null) {
                idsByPoint.computeIfAbsent(point, ignored -> new ArrayList<>()).add(id);
            }
        }
        List<GeoPoint> points = new ArrayList<>(idsByPoint.keySet());
        TravelMatrix.Builder builder = new TravelMatrix.Builder();
        idsByPoint.values().forEach(ids -> addColocated(builder, ids));
        if (points.size() < 2) {
            return builder.build();
        }

        Map<RoutingPort.Leg, TravelEstimate> answered = routingPort.matrix(companyId, points, points);
        int filled = 0;
        int missing = 0;
        for (GeoPoint origin : points) {
            for (GeoPoint destination : points) {
                if (origin == destination) {
                    continue;
                }
                RoutingPort.Leg leg = new RoutingPort.Leg(origin, destination);
                TravelEstimate estimate = answered.get(leg);
                if (estimate == null && !origin.sameAs(destination)) {
                    estimate = routingPort.quickEstimate(origin, destination).orElse(null);
                    if (estimate == null) {
                        missing++;
                    } else {
                        filled++;
                    }
                }
                for (UUID from : idsByPoint.get(origin)) {
                    for (UUID to : idsByPoint.get(destination)) {
                        builder.add(from, to, estimate);
                    }
                }
            }
        }
        int wanted = points.size() * (points.size() - 1);
        if (missing > 0) {
            // Not even an estimate: a half-measured day is worse than none (an absent leg reads as
            // zero km), so the day is planned as before V38 - and the log says so.
            log.warn("planning: {} of the {} legs between {} located places could not be measured or estimated;"
                    + " planning this day without distances rather than on a partial matrix.",
                    missing, wanted, points.size());
            return TravelMatrix.EMPTY;
        }
        if (filled > 0) {
            log.warn("planning: routing left {} of the {} legs between {} located places unanswered; they are"
                    + " planned on the local estimate (FALLBACK) rather than without distances.",
                    filled, wanted, points.size());
        }
        return builder.build();
    }

    /**
     * Places on the same point are zero kilometres and zero minutes apart. A fact of the
     * coordinates rather than an estimate, so it does not mark the day's distances as estimated;
     * the time spent walking between stalls is each place's own service time.
     */
    private static void addColocated(TravelMatrix.Builder builder, List<UUID> ids) {
        if (ids.size() < 2) {
            return;
        }
        TravelEstimate zero = TravelEstimate.computed(java.math.BigDecimal.ZERO.setScale(3), java.time.Duration.ZERO,
                CO_LOCATED, com.ebim.tms.shared.reference.RoutingSource.PROVIDER, java.time.OffsetDateTime.now());
        for (UUID from : ids) {
            for (UUID to : ids) {
                builder.add(from, to, zero);
            }
        }
    }
}
