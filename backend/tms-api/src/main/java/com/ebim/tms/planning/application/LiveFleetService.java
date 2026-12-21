package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.LiveFleetView.EtaBasis;
import com.ebim.tms.planning.application.port.LiveFleetQueriesPort;
import com.ebim.tms.planning.application.port.LiveFleetQueriesPort.NextStop;
import com.ebim.tms.planning.application.port.LiveFleetQueriesPort.OnRoadTrip;
import com.ebim.tms.planning.application.port.LiveFleetQueriesPort.StopRow;
import com.ebim.tms.planning.application.port.PlanningRunStorePort;
import com.ebim.tms.planning.application.port.TripOrderAssignmentStorePort;
import com.ebim.tms.planning.domain.AssignmentStatus;
import com.ebim.tms.planning.domain.EtaSource;
import com.ebim.tms.planning.domain.LiveFleetAssessment;
import com.ebim.tms.planning.domain.LiveFleetAssessment.MarkerState;
import com.ebim.tms.planning.domain.LiveFleetAssessment.ScheduleState;
import com.ebim.tms.planning.domain.LiveFleetAssessment.Signal;
import com.ebim.tms.planning.domain.PlanningRun;
import com.ebim.tms.planning.domain.StopExecutionStatus;
import com.ebim.tms.planning.domain.StopSchedule;
import com.ebim.tms.planning.domain.StopScheduleEngine;
import com.ebim.tms.planning.domain.TripOrderAssignment;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.reference.CarrierLookupPort;
import com.ebim.tms.shared.reference.DestinationLookupPort;
import com.ebim.tms.shared.reference.DriverLookupPort;
import com.ebim.tms.shared.reference.DriverReference;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.LatestPositionPort;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.OrderPlanningPort;
import com.ebim.tms.shared.reference.OriginLookupPort;
import com.ebim.tms.shared.reference.PlannableOrder;
import com.ebim.tms.shared.reference.ReportedPosition;
import com.ebim.tms.shared.reference.RoutingPort;
import com.ebim.tms.shared.reference.TravelEstimate;
import com.ebim.tms.shared.reference.VehicleCapacityReference;
import com.ebim.tms.shared.reference.VehicleLookupPort;
import com.ebim.tms.shared.reference.VehicleTelematicsPort;
import com.ebim.tms.shared.security.CompanyScope;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The live fleet map (ADR-033): every trip on the road, where its vehicle last reported, and how
 * it stands against its next stop's window.
 *
 * <p><b>Read-only and informative.</b> It writes nothing - not a status, not an ETA stamp, not a
 * routing cache row - and nothing it computes moves a lifecycle (ADR-007). The live estimate is
 * {@link RoutingPort#quickEstimate}, the local geodesic, so a poll never pays a vendor and never
 * grows {@code tms.travel_estimate}; it is stamped {@code FALLBACK} and drawn as an estimate.
 *
 * <p><b>Cheap.</b> One statement for the trips ({@link LiveFleetQueriesPort#onRoad}), one for their
 * latest positions ({@link LatestPositionPort}), then one batched lookup per foreign name. Nothing
 * per vehicle goes to the database.
 */
@Service
public class LiveFleetService {

    private final LiveFleetQueriesPort queries;
    private final LatestPositionPort positions;
    private final RoutingPort routing;
    private final DestinationLookupPort destinations;
    private final OriginLookupPort origins;
    private final PlanningRunStorePort planningRuns;
    private final CarrierLookupPort carriers;
    private final VehicleLookupPort vehicles;
    private final DriverLookupPort drivers;
    private final TripOrderAssignmentStorePort assignments;
    private final OrderPlanningPort orders;
    private final LiveFleetProperties properties;
    private final Clock clock;
    private final VehicleTelematicsPort telematics;
    /** ADR-047: when a stationary vehicle becomes «Detenido» on the map, and the radius that is "not moving". */
    private final com.ebim.tms.planning.application.review.ExecutionReviewProperties review;

    @SuppressWarnings("java:S107")
    public LiveFleetService(LiveFleetQueriesPort queries, LatestPositionPort positions, RoutingPort routing,
            DestinationLookupPort destinations, OriginLookupPort origins, PlanningRunStorePort planningRuns,
            CarrierLookupPort carriers, VehicleLookupPort vehicles, DriverLookupPort drivers,
            TripOrderAssignmentStorePort assignments, OrderPlanningPort orders, LiveFleetProperties properties,
            Clock clock, VehicleTelematicsPort telematics,
            com.ebim.tms.planning.application.review.ExecutionReviewProperties review) {
        this.review = review;
        this.telematics = telematics;
        this.queries = queries;
        this.positions = positions;
        this.routing = routing;
        this.destinations = destinations;
        this.origins = origins;
        this.planningRuns = planningRuns;
        this.carriers = carriers;
        this.vehicles = vehicles;
        this.drivers = drivers;
        this.assignments = assignments;
        this.orders = orders;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public LiveFleetView fleet(CompanyScope scope) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        List<OnRoadTrip> trips = queries.onRoad(scope.companyId(), properties.maxVehicles());
        List<LiveFleetView.Vehicle> vehicleViews = assemble(scope, trips, now);

        int onTime = 0;
        int atRisk = 0;
        int late = 0;
        int noSignal = 0;
        int unknown = 0;
        for (LiveFleetView.Vehicle vehicle : vehicleViews) {
            switch (vehicle.state()) {
                case ON_TIME -> onTime++;
                case AT_RISK -> atRisk++;
                case LATE -> late++;
                case NO_SIGNAL -> noSignal++;
                case UNKNOWN -> unknown++;
            }
        }
        return new LiveFleetView(now, properties.staleAfter().toSeconds(), properties.refreshInterval().toSeconds(),
                new LiveFleetView.Totals(vehicleViews.size(), onTime, atRisk, late, noSignal, unknown), vehicleViews);
    }

    /** One trip on the road with its stops, trail and next-stop orders; 404 when it is not on the road. */
    @Transactional(readOnly = true)
    public LiveFleetView.TripDetail trip(CompanyScope scope, UUID tripId) {
        UUID companyId = scope.companyId();
        OffsetDateTime now = OffsetDateTime.now(clock);
        OnRoadTrip trip = queries.onRoadTrip(companyId, tripId)
                .orElseThrow(() -> new ResourceNotFoundException("Trip " + tripId + " is not on the road."));
        LiveFleetView.Vehicle vehicle = assemble(scope, List.of(trip), now).getFirst();

        List<StopRow> stops = queries.stopsOf(companyId, List.of(tripId));
        Map<UUID, MasterReference> places = lookup(stops.stream().map(StopRow::destinationId),
                ids -> destinations.findAllInCompany(ids, companyId));
        List<LiveFleetView.Stop> stopViews = stops.stream().map(stop -> {
            MasterReference place = get(places, stop.destinationId());
            return new LiveFleetView.Stop(stop.stopId(), stop.sequence(), place == null ? null : place.name(),
                    place == null ? null : place.address(), place == null ? null : place.latitude(),
                    place == null ? null : place.longitude(), StopExecutionStatus.valueOf(stop.executionStatus()),
                    stop.windowStart(), stop.windowEnd(), stop.plannedEtaAt(), stop.actualArrivalAt(),
                    stop.actualDepartureAt());
        }).toList();

        LiveFleetView.Place origin = Optional.ofNullable(trip.planningRunId())
                .flatMap(runId -> planningRuns.findByIdAndCompanyId(runId, companyId))
                .map(PlanningRun::originId)
                .flatMap(originId -> Optional.ofNullable(
                        origins.findAllInCompany(Set.of(originId), companyId).get(originId)))
                .map(place -> new LiveFleetView.Place(place.name(), place.latitude(), place.longitude()))
                .orElse(null);

        List<LiveFleetView.TrackPoint> track = positions.recentTrack(companyId, tripId, properties.trackPoints())
                .stream()
                .map(point -> new LiveFleetView.TrackPoint(point.latitude(), point.longitude(), point.occurredAt(),
                        point.provider()))
                .toList();

        return new LiveFleetView.TripDetail(vehicle, origin, stopViews, track, nextStopOrders(scope, trip));
    }

    private List<LiveFleetView.OrderRef> nextStopOrders(CompanyScope scope, OnRoadTrip trip) {
        if (trip.nextStop() == null || trip.nextStop().destinationId() == null) {
            return List.of();
        }
        UUID companyId = scope.companyId();
        Set<UUID> orderIds = assignments.findByCompanyIdAndTripIdInAndStatus(companyId, List.of(trip.tripId()),
                        AssignmentStatus.ACTIVE).stream()
                .map(TripOrderAssignment::orderId)
                .collect(Collectors.toSet());
        if (orderIds.isEmpty()) {
            return List.of();
        }
        UUID destination = trip.nextStop().destinationId();
        return orders.findAllInCompany(orderIds, companyId).values().stream()
                .filter(order -> destination.equals(order.destinationId()))
                .sorted(Comparator.comparing(PlannableOrder::orderNumber, Comparator.nullsLast(String::compareTo)))
                .map(order -> new LiveFleetView.OrderRef(order.id(), order.orderNumber(), order.customerName()))
                .toList();
    }

    private List<LiveFleetView.Vehicle> assemble(CompanyScope scope, List<OnRoadTrip> trips, OffsetDateTime now) {
        if (trips.isEmpty()) {
            return List.of();
        }
        UUID companyId = scope.companyId();
        ZoneId zone = scope.zoneId();

        Map<UUID, ReportedPosition> latest = positions.latestByTrip(companyId,
                trips.stream().map(OnRoadTrip::tripId).toList());
        Map<UUID, MasterReference> carrierRefs = lookup(trips.stream().map(OnRoadTrip::carrierId),
                ids -> carriers.findAllInCompany(ids, companyId));
        Map<UUID, VehicleCapacityReference> vehicleRefs = lookup(trips.stream()
                .filter(trip -> trip.dispatchPlate() == null).map(OnRoadTrip::vehicleId),
                ids -> vehicles.findAllInCompany(ids, companyId));
        Map<UUID, DriverReference> driverRefs = lookup(trips.stream()
                .filter(trip -> trip.dispatchDriverName() == null).map(OnRoadTrip::driverId),
                ids -> drivers.findAllInCompany(ids, companyId));
        Map<UUID, MasterReference> stopPlaces = lookup(trips.stream()
                .map(OnRoadTrip::nextStop).filter(Objects::nonNull).map(NextStop::destinationId),
                ids -> destinations.findAllInCompany(ids, companyId));

        // A truck with its own GPS (a mapped device on an enabled connection) versus one seen only
        // through the driver's phone: the office asks the driver to share only in the second case.
        Set<UUID> withGps = telematics.vehiclesWithGps(companyId,
                trips.stream().map(OnRoadTrip::vehicleId).filter(Objects::nonNull).toList());
        // ADR-047: «Detenido N min» - one batched statement, never a query per vehicle.
        int stoppedAfter = review.liveStoppedMinutes();
        Map<UUID, OffsetDateTime> stationary = positions.stationarySinceByTrip(companyId,
                trips.stream().map(OnRoadTrip::tripId).toList(), review.stationaryRadiusM(),
                Math.max(stoppedAfter * 8, 180));

        List<LiveFleetView.Vehicle> result = new ArrayList<>(trips.size());
        for (OnRoadTrip trip : trips) {
            ReportedPosition position = latest.get(trip.tripId());
            Signal signal = LiveFleetAssessment.signal(position == null ? null : position.occurredAt(), now,
                    properties.staleAfter());

            NextStop next = trip.nextStop();
            MasterReference place = next == null ? null : get(stopPlaces, next.destinationId());
            Estimate estimate = estimate(next, place, position, now, zone);
            ScheduleState schedule = next == null
                    ? (trip.openIncidents() > 0 ? ScheduleState.AT_RISK : ScheduleState.ON_TIME)
                    : LiveFleetAssessment.schedule(estimate.at(), isAtStop(next), next.windowEnd(), zone, now,
                            properties.riskMargin(), trip.openIncidents());
            MarkerState state = LiveFleetAssessment.marker(signal, schedule);

            MasterReference carrier = get(carrierRefs, trip.carrierId());
            VehicleCapacityReference vehicle = get(vehicleRefs, trip.vehicleId());
            DriverReference driver = get(driverRefs, trip.driverId());

            // Stopped long enough, with a live signal, and not at a stop it is serving or about to serve.
            OffsetDateTime stoppedSince = stationary.get(trip.tripId());
            Integer stoppedMinutes = stoppedSince == null ? null
                    : (int) Math.max(0, Duration.between(stoppedSince, now).toMinutes());
            boolean nearNextStop = next != null && place != null && place.hasCoordinates() && position != null
                    && com.ebim.tms.planning.application.review.ExecutionReviewAnalyzer.haversine(
                            position.latitude().doubleValue(), position.longitude().doubleValue(),
                            place.latitude().doubleValue(), place.longitude().doubleValue()) <= review.defaultGeofenceM();
            boolean stopped = stoppedMinutes != null && stoppedMinutes >= stoppedAfter && signal != Signal.NONE
                    && (next == null || !isAtStop(next)) && !nearNextStop;

            result.add(new LiveFleetView.Vehicle(trip.tripId(), trip.shipmentNumber(), TripStatus.IN_TRANSIT,
                    trip.carrierId(), carrier == null ? null : carrier.name(),
                    trip.dispatchPlate() != null ? trip.dispatchPlate() : vehicle == null ? null : vehicle.licensePlate(),
                    trip.dispatchDriverName() != null ? trip.dispatchDriverName()
                            : driver == null ? null : driver.fullName(),
                    trip.actualDepartureAt(), state, signal, schedule,
                    position == null ? null : new LiveFleetView.Position(position.latitude(), position.longitude(),
                            position.occurredAt(), position.provider(), position.speedKph(),
                            position.headingDegrees(),
                            Math.max(0, Duration.between(position.occurredAt(), now).toSeconds())),
                    next == null ? null : nextStopView(next, place, estimate, zone),
                    trip.stopsDone(), trip.stopsTotal(), trip.openIncidents(),
                    trip.vehicleId() != null && withGps.contains(trip.vehicleId()),
                    stopped ? stoppedSince : null, stopped ? stoppedMinutes : null));
        }
        return result;
    }

    /**
     * When the vehicle is expected at its next stop. In order: already there (the arrival is the
     * answer), from the last position (local estimate through StopScheduleEngine, so the window is
     * read exactly as ADR-011 reads it), from the stamped plan, or not at all.
     */
    Estimate estimate(NextStop next, MasterReference place, ReportedPosition position, OffsetDateTime now,
            ZoneId zone) {
        if (next == null) {
            return Estimate.NONE;
        }
        if (isAtStop(next) && next.actualArrivalAt() != null) {
            return new Estimate(next.actualArrivalAt(), EtaBasis.AT_STOP, null);
        }
        GeoPoint to = place == null ? null : GeoPoint.of(place.latitude(), place.longitude());
        GeoPoint from = position == null ? null : GeoPoint.of(position.latitude(), position.longitude());
        if (to != null && from != null) {
            Optional<TravelEstimate> travel = routing.quickEstimate(from, to);
            if (travel.isPresent()) {
                List<StopSchedule> schedule = StopScheduleEngine.schedule(now, zone, List.of(new StopScheduleEngine.Leg(
                        next.sequence(), travel.get().travelMinutes(),
                        travel.get().isEstimated() ? EtaSource.FALLBACK : EtaSource.MEASURED_ROUTE, 0,
                        next.windowStart(), next.windowEnd())));
                StopSchedule stop = schedule.getFirst();
                if (stop.isScheduled()) {
                    return new Estimate(stop.arrivalAt(), EtaBasis.LIVE_POSITION, stop.source());
                }
            }
        }
        if (next.plannedEtaAt() != null) {
            return new Estimate(next.plannedEtaAt(), EtaBasis.PLAN,
                    next.plannedEtaSource() == null ? null : EtaSource.valueOf(next.plannedEtaSource()));
        }
        return Estimate.NONE;
    }

    private static LiveFleetView.NextStop nextStopView(NextStop next, MasterReference place, Estimate estimate,
            ZoneId zone) {
        long minutesLate = 0;
        if (estimate.at() != null && next.windowEnd() != null) {
            OffsetDateTime closes = estimate.at().atZoneSameInstant(zone).toLocalDate().atTime(next.windowEnd())
                    .atZone(zone).toOffsetDateTime();
            minutesLate = Math.max(0, Duration.between(closes, estimate.at()).toMinutes());
        }
        return new LiveFleetView.NextStop(next.stopId(), next.sequence(), place == null ? null : place.name(),
                place == null ? null : place.latitude(), place == null ? null : place.longitude(),
                StopExecutionStatus.valueOf(next.executionStatus()), next.windowStart(), next.windowEnd(),
                estimate.at(), estimate.basis(), estimate.source(), minutesLate);
    }

    private static boolean isAtStop(NextStop next) {
        return "ARRIVED".equals(next.executionStatus()) || "IN_SERVICE".equals(next.executionStatus());
    }

    record Estimate(OffsetDateTime at, EtaBasis basis, EtaSource source) {
        static final Estimate NONE = new Estimate(null, null, null);
    }

    private static <T> Map<UUID, T> lookup(Stream<UUID> ids, Function<Set<UUID>, Map<UUID, T>> loader) {
        Set<UUID> wanted = ids.filter(Objects::nonNull).collect(Collectors.toSet());
        return wanted.isEmpty() ? Map.of() : loader.apply(wanted);
    }

    /** {@code Map.of()} refuses a null key. */
    private static <T> T get(Map<UUID, T> map, UUID id) {
        return id == null ? null : map.get(id);
    }
}
