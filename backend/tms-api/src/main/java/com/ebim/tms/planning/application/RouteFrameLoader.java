package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.EnRoutePlanner.StopState;
import com.ebim.tms.planning.domain.PlanningRun;
import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.planning.domain.TripStop;
import com.ebim.tms.planning.infrastructure.PlanningRunRepository;
import com.ebim.tms.shared.reference.DestinationLookupPort;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.LatestPositionPort;
import com.ebim.tms.shared.reference.LocationTimeZonePort;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.OriginLookupPort;
import com.ebim.tms.shared.reference.ReportedPosition;
import com.ebim.tms.shared.reference.RoutingPort;
import com.ebim.tms.shared.reference.StopServicePort;
import com.ebim.tms.shared.reference.TravelEstimate;
import com.ebim.tms.shared.security.CompanyScope;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Gathers what a {@link RouteFrame} needs for one trip (ADR-037): its places, service times, windows
 * and zone, where its vehicle is now, and the legs between them.
 *
 * <p><b>Two kinds of leg.</b> Between fixed places (origin, stops) the legs come from
 * {@link RoutingPort#matrix} - cached per company, a road provider when one is configured (ADR-010).
 * From a reported position they come from {@link RoutingPort#quickEstimate}: the local geodesic,
 * never cached and never sent to a vendor, because the point moves (ADR-033 section 4). The frame's
 * provenance then says {@code ESTIMATE}, which is the truth.
 */
@Component
public class RouteFrameLoader {

    private final PlanningRunRepository planningRunRepository;
    private final RoutingPort routingPort;
    private final StopServicePort stopServicePort;
    private final LocationTimeZonePort timeZonePort;
    private final OriginLookupPort originLookupPort;
    private final DestinationLookupPort destinationLookupPort;
    private final LatestPositionPort positions;
    private final DynamicPlanningProperties properties;
    private final Clock clock;

    @SuppressWarnings("java:S107")
    public RouteFrameLoader(PlanningRunRepository planningRunRepository, RoutingPort routingPort,
            StopServicePort stopServicePort, LocationTimeZonePort timeZonePort, OriginLookupPort originLookupPort,
            DestinationLookupPort destinationLookupPort, LatestPositionPort positions,
            DynamicPlanningProperties properties, Clock clock) {
        this.planningRunRepository = planningRunRepository;
        this.routingPort = routingPort;
        this.stopServicePort = stopServicePort;
        this.timeZonePort = timeZonePort;
        this.originLookupPort = originLookupPort;
        this.destinationLookupPort = destinationLookupPort;
        this.positions = positions;
        this.properties = properties;
        this.clock = clock;
    }

    OffsetDateTime now() {
        return OffsetDateTime.now(clock);
    }

    /** The trip's stops, in sequence, as the planners need them. */
    static List<StopState> stopStates(Trip trip) {
        return trip.stops().stream()
                .sorted(Comparator.comparingInt(TripStop::sequence))
                .map(stop -> new StopState(stop.id(), stop.destinationId(), stop.sequence(), stop.executionStatus(),
                        stop.actualArrivalAt(), stop.actualDepartureAt()))
                .toList();
    }

    /** The run's origin, or null for a run that has none. */
    MasterReference originOf(CompanyScope scope, Trip trip) {
        UUID originId = planningRunRepository.findByIdAndCompanyId(trip.planningRunId(), scope.companyId())
                .map(PlanningRun::originId).orElse(null);
        return originId == null ? null
                : originLookupPort.findAllInCompany(Set.of(originId), scope.companyId()).get(originId);
    }

    /**
     * The frame of one trip.
     *
     * @param extraDestination a destination the trip does not stop at yet (an urgent order's), or null
     * @param extraWindow      the window that destination would carry
     */
    RouteFrame frame(CompanyScope scope, Trip trip, UUID extraDestination, RouteFrame.Window extraWindow) {
        Set<UUID> destinationIds = new LinkedHashSet<>();
        trip.stops().forEach(stop -> destinationIds.add(stop.destinationId()));
        if (extraDestination != null) {
            destinationIds.add(extraDestination);
        }
        Map<UUID, MasterReference> places = destinationIds.isEmpty() ? Map.of()
                : destinationLookupPort.findAllInCompany(destinationIds, scope.companyId());
        Map<UUID, Integer> serviceMinutes = destinationIds.isEmpty() ? Map.of()
                : stopServicePort.findServiceMinutes(destinationIds, scope.companyId());

        Map<UUID, RouteFrame.Window> windows = new HashMap<>();
        trip.stops().forEach(stop -> windows.put(stop.destinationId(),
                new RouteFrame.Window(stop.serviceWindowStart(), stop.serviceWindowEnd())));
        if (extraDestination != null && extraWindow != null) {
            windows.merge(extraDestination, extraWindow, RouteFrameLoader::envelope);
        }

        ZoneId zone = destinationIds.isEmpty() ? scope.zoneId()
                : timeZonePort.findTimeZone(destinationIds.iterator().next(), scope.companyId())
                        .map(ZoneId::of).orElseGet(scope::zoneId);
        MasterReference origin = originOf(scope, trip);
        OffsetDateTime now = now();
        VehicleStart start = startOf(scope, trip, places, serviceMinutes, origin, zone, now);

        List<GeoPoint> fixedPoints = new ArrayList<>();
        if (!start.moving() && start.point() != null) {
            fixedPoints.add(start.point());
        }
        if (origin != null && origin.hasCoordinates()) {
            addDistinct(fixedPoints, GeoPoint.of(origin.latitude(), origin.longitude()));
        }
        places.values().forEach(place -> addDistinct(fixedPoints, GeoPoint.of(place.latitude(), place.longitude())));
        Map<RoutingPort.Leg, TravelEstimate> matrix = fixedPoints.size() < 2 ? Map.of()
                : routingPort.matrix(scope.companyId(), fixedPoints, fixedPoints);

        Map<RoutingPort.Leg, Optional<TravelEstimate>> quick = new HashMap<>();
        RouteFrame.LegSource legs = (from, to) -> {
            if (start.moving() && start.point() != null && from.sameAs(start.point())) {
                return quick.computeIfAbsent(new RoutingPort.Leg(from, to),
                        leg -> routingPort.quickEstimate(leg.origin(), leg.destination())).orElse(null);
            }
            return matrix.get(new RoutingPort.Leg(from, to));
        };
        return new RouteFrame(start, zone, places, serviceMinutes, windows, legs);
    }

    /**
     * On the road: {@link EnRoutePlanner#startOf}. Before departure: the origin, at the planned departure
     * (the default shift start when there is none), never before now.
     */
    private VehicleStart startOf(CompanyScope scope, Trip trip, Map<UUID, MasterReference> places,
            Map<UUID, Integer> serviceMinutes, MasterReference origin, ZoneId zone, OffsetDateTime now) {
        if (trip.status() == TripStatus.IN_TRANSIT) {
            Optional<ReportedPosition> position = Optional.ofNullable(
                    positions.latestByTrip(scope.companyId(), List.of(trip.id())).get(trip.id()));
            return EnRoutePlanner.startOf(stopStates(trip), places, serviceMinutes, position,
                    properties.positionMaxAge(), origin, trip.actualDepartureAt(), now);
        }
        OffsetDateTime planned = trip.plannedDepartureAt() != null ? trip.plannedDepartureAt()
                : trip.planningDate().atTime(PlanningShift.DEFAULT_DEPARTURE).atZone(zone).toOffsetDateTime();
        return EnRoutePlanner.start(VehicleStart.Source.PLANNED_DEPARTURE, origin,
                planned.isBefore(now) ? now : planned, null);
    }

    private static void addDistinct(List<GeoPoint> points, GeoPoint point) {
        if (point != null && points.stream().noneMatch(point::sameAs)) {
            points.add(point);
        }
    }

    /** TripStopPlanner's rule: the earliest opening and the latest closing of the orders served there. */
    private static RouteFrame.Window envelope(RouteFrame.Window current, RouteFrame.Window added) {
        return new RouteFrame.Window(
                current.start() == null ? added.start()
                        : added.start() == null || current.start().isBefore(added.start()) ? current.start()
                                : added.start(),
                current.end() == null ? added.end()
                        : added.end() == null || current.end().isAfter(added.end()) ? current.end() : added.end());
    }
}
