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

    private final RoutingPort routingPort;

    public PlanningTravelResolver(RoutingPort routingPort) {
        this.routingPort = routingPort;
    }

    /**
     * Every ordered pair of {@code placeIds} that has coordinates in {@code places}. Places without
     * coordinates are absent, which every engine already treats as "unknown".
     */
    public TravelMatrix resolve(UUID companyId, List<UUID> placeIds, Map<UUID, MasterReference> places) {
        Map<GeoPoint, UUID> idByPoint = new LinkedHashMap<>();
        List<GeoPoint> points = new ArrayList<>();
        for (UUID id : placeIds.stream().distinct().toList()) {
            MasterReference place = places.get(id);
            GeoPoint point = place == null ? null : GeoPoint.of(place.latitude(), place.longitude());
            if (point != null && idByPoint.putIfAbsent(point, id) == null) {
                points.add(point);
            }
        }
        if (points.size() < 2) {
            return TravelMatrix.EMPTY;
        }

        Map<RoutingPort.Leg, TravelEstimate> answered = routingPort.matrix(companyId, points, points);
        TravelMatrix.Builder builder = new TravelMatrix.Builder();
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
                builder.add(idByPoint.get(origin), idByPoint.get(destination), estimate);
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
}
