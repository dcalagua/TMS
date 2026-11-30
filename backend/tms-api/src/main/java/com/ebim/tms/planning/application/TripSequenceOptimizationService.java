package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.SequenceOptimizationView.LastChange;
import com.ebim.tms.planning.application.SequenceOptimizationView.Place;
import com.ebim.tms.planning.application.SequenceOptimizationView.Plan;
import com.ebim.tms.planning.application.SequenceOptimizationView.Stop;
import com.ebim.tms.planning.application.optimization.RouteOptimizationProperties;
import com.ebim.tms.planning.application.optimization.RouteSequenceOptimizer;
import com.ebim.tms.planning.application.optimization.VrpProblem;
import com.ebim.tms.planning.application.optimization.VrpSolution;
import com.ebim.tms.planning.domain.EtaSource;
import com.ebim.tms.planning.domain.PlanningRun;
import com.ebim.tms.planning.domain.ShipmentEventType;
import com.ebim.tms.planning.domain.StopSchedule;
import com.ebim.tms.planning.domain.StopScheduleEngine;
import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.planning.domain.TripStop;
import com.ebim.tms.planning.infrastructure.PlanningRunRepository;
import com.ebim.tms.planning.infrastructure.TripRepository;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditAction;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.audit.AuditAggregateType;
import com.ebim.tms.shared.audit.AuditRecorder;
import com.ebim.tms.shared.reference.DestinationLookupPort;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.LocationTimeZonePort;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.OriginLookupPort;
import com.ebim.tms.shared.reference.RoutingPort;
import com.ebim.tms.shared.reference.StopServicePort;
import com.ebim.tms.shared.reference.TravelEstimate;
import com.ebim.tms.shared.security.CompanyScope;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resequences one trip's stops (ADR-034): proposes the best order, measures any order a planner
 * drafts by hand, and applies the one they choose.
 *
 * <h2>Proposes; a person applies</h2>
 *
 * <p>{@link #propose} and {@link #preview} write nothing. {@link #apply} is the only write, it takes
 * the trip version the planner saw, and it is refused once the vehicle has left: a stop order is a
 * plan, and a shipment that is {@code IN_TRANSIT} is being driven to the order it already has. The
 * optimiser never resequences a trip by itself.
 *
 * <h2>The same figures everywhere</h2>
 *
 * <p>Kilometres come from {@link RoutingPort} (ADR-010) exactly as the trip workspace's
 * {@code TripRoutingService} measures them - open run, origin to last stop - and ETAs from
 * {@link StopScheduleEngine} exactly as {@code StopEtaService} computes them (ADR-011), so the
 * "before" this shows is the figure the planner already sees on the trip, and the "after" is what it
 * will show once applied. Every figure carries its provenance: {@code ESTIMATE} when any leg came
 * from the geodesic estimator, {@code ROAD} when a router measured them all.
 *
 * <h2>Never worse than what is there</h2>
 *
 * <p>The proposal is the optimiser's order only when it misses fewer windows, or as many and drives
 * fewer kilometres. Otherwise the current order comes back with {@code improved = false}: a
 * metaheuristic that occasionally returns a worse tour must not be able to talk a planner into it.
 */
@Service
public class TripSequenceOptimizationService {

    /** The states a stop order may still change in: before the vehicle leaves. */
    static final Set<TripStatus> RESEQUENCEABLE =
            EnumSet.of(TripStatus.DRAFT, TripStatus.CONFIRMED, TripStatus.READY_FOR_DISPATCH);

    private static final String MANUAL = "MANUAL";

    private final TripRepository tripRepository;
    private final PlanningRunRepository planningRunRepository;
    private final RoutingPort routingPort;
    private final StopServicePort stopServicePort;
    private final LocationTimeZonePort timeZonePort;
    private final OriginLookupPort originLookupPort;
    private final DestinationLookupPort destinationLookupPort;
    private final RouteSequenceOptimizer optimizer;
    private final RouteOptimizationProperties properties;
    private final StopEtaService stopEtaService;
    private final TripService tripService;
    private final AuditActorProvider auditActorProvider;
    private final AuditRecorder auditRecorder;
    private final ShipmentEventPublisher events;
    /** V89 (ADR-039): a new order on a trip the driver already sees rings their phone. */
    private final DriverPushTrigger driverPush;

    public TripSequenceOptimizationService(TripRepository tripRepository,
            PlanningRunRepository planningRunRepository, RoutingPort routingPort, StopServicePort stopServicePort,
            LocationTimeZonePort timeZonePort, OriginLookupPort originLookupPort,
            DestinationLookupPort destinationLookupPort, RouteSequenceOptimizer optimizer,
            RouteOptimizationProperties properties, StopEtaService stopEtaService, TripService tripService,
            AuditActorProvider auditActorProvider, AuditRecorder auditRecorder, ShipmentEventPublisher events,
            DriverPushTrigger driverPush) {
        this.driverPush = driverPush;
        this.events = events;
        this.tripRepository = tripRepository;
        this.planningRunRepository = planningRunRepository;
        this.routingPort = routingPort;
        this.stopServicePort = stopServicePort;
        this.timeZonePort = timeZonePort;
        this.originLookupPort = originLookupPort;
        this.destinationLookupPort = destinationLookupPort;
        this.optimizer = optimizer;
        this.properties = properties;
        this.stopEtaService = stopEtaService;
        this.tripService = tripService;
        this.auditActorProvider = auditActorProvider;
        this.auditRecorder = auditRecorder;
    }

    /** The optimiser's best order for the trip, against the current one. Writes nothing. */
    @Transactional(readOnly = true)
    public SequenceOptimizationView propose(CompanyScope scope, UUID tripId) {
        Trip trip = requireTrip(scope, tripId);
        Context context = context(scope, trip);
        Plan current = context.evaluate(currentOrder(trip));

        List<UUID> optimised = optimise(context, trip);
        Plan candidate = context.evaluate(optimised);
        boolean improved = isBetter(candidate, current);
        return view(trip, context, current, improved ? candidate : current, optimizer.algorithm(), improved);
    }

    /** Any order the route editor is considering, measured like a proposal. Writes nothing. */
    @Transactional(readOnly = true)
    public SequenceOptimizationView preview(CompanyScope scope, UUID tripId, SequencePreviewRequest request) {
        Trip trip = requireTrip(scope, tripId);
        requireSameStops(trip, request.destinationIds());
        Context context = context(scope, trip);
        Plan current = context.evaluate(currentOrder(trip));
        Plan drafted = context.evaluate(request.destinationIds());
        return view(trip, context, current, drafted, MANUAL, isBetter(drafted, current));
    }

    /**
     * Writes the order the planner chose, records who chose it and what it measured (V78), recomputes
     * the ETAs when the trip has a departure to compute them from, and audits the change.
     */
    @Transactional
    public TripDetailView apply(CompanyScope scope, UUID tripId, SequenceApplyRequest request) {
        // FOR UPDATE, not ForAssignment: that one increments the version on load, and the caller's
        // version must be compared against the persisted one first (TripService.updateVehicle's rule).
        // The sequence columns this writes dirty the row, so the version still moves on save.
        Trip trip = tripRepository.findByIdAndCompanyIdForUpdate(tripId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Trip " + tripId + " was not found."));
        if (!RESEQUENCEABLE.contains(trip.status())) {
            throw new ConflictException("Shipment " + trip.shipmentNumber() + " is " + trip.status()
                    + " and its stop order can no longer be changed.");
        }
        if (request.version() != trip.version()) {
            throw new ConflictException("This trip was changed by someone else since it was loaded. Reload and try again.");
        }
        requireSameStops(trip, request.destinationIds());
        UUID actorId = auditActorProvider.requireAppUserId();

        Context context = context(scope, trip);
        Plan before = context.evaluate(currentOrder(trip));
        Plan after = context.evaluate(request.destinationIds());
        String source = request.sourceOrDefault();

        trip.resequence(request.destinationIds(), source, before.distanceKm(), after.distanceKm(),
                OffsetDateTime.now(), actorId);
        try {
            tripRepository.saveAndFlush(trip);
        } catch (ObjectOptimisticLockingFailureException raced) {
            throw new ConflictException("This trip was changed by someone else since it was loaded. Reload and try again.");
        }

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("change", "STOP_SEQUENCE");
        metadata.put("shipmentNumber", trip.shipmentNumber());
        metadata.put("source", source);
        metadata.put("algorithm", MANUAL.equals(source) ? MANUAL : optimizer.algorithm());
        metadata.put("provenance", context.provenance());
        metadata.put("distanceKmBefore", before.distanceKm().toPlainString());
        metadata.put("distanceKmAfter", after.distanceKm().toPlainString());
        metadata.put("windowViolationsBefore", before.windowViolations());
        metadata.put("windowViolationsAfter", after.windowViolations());
        auditRecorder.record(scope, AuditAggregateType.TRIP, trip.id(), AuditAction.UPDATE, metadata);

        // A committed plan has been seen outside (ADR-013): the warehouse learns its stop order changed
        // through the same SHIPMENT_CHANGED (TRANSPORT_PLAN_UPDATED) a driver change emits. A draft is
        // nobody else's business yet.
        if (trip.confirmedAt() != null) {
            Map<String, Object> change = new LinkedHashMap<>();
            change.put("change", "STOP_SEQUENCE");
            change.put("source", source);
            events.publish(scope, trip, ShipmentEventType.SHIPMENT_CHANGED, OffsetDateTime.now(), change);
        }
        // Only when the carrier's portal already shows the trip (a warehouse dispatch is on file).
        OffsetDateTime resequencedAt = OffsetDateTime.now();
        driverPush.stopsResequenced(scope, trip, String.valueOf(resequencedAt.toInstant().toEpochMilli()),
                resequencedAt);

        if (trip.plannedDepartureAt() != null) {
            stopEtaService.recompute(scope, trip.id());
        }
        return tripService.get(scope, trip.id());
    }

    // --- the optimisation ------------------------------------------------------------------

    /**
     * The optimiser's order. Stops with no coordinates cannot be placed on a map, let alone in a
     * tour, so they keep their relative order behind the located ones and are reported.
     */
    private List<UUID> optimise(Context context, Trip trip) {
        List<UUID> current = currentOrder(trip);
        List<UUID> located = current.stream().filter(id -> context.pointOf(id) != null).toList();
        List<UUID> unlocated = current.stream().filter(id -> context.pointOf(id) == null).toList();
        if (located.size() < 2) {
            return current;
        }

        int size = located.size() + 1;
        double[][] km = new double[size][size];
        double[][] minutes = new double[size][size];
        GeoPoint originPoint = context.originPoint();
        for (int from = 0; from < size; from++) {
            GeoPoint a = from == 0 ? originPoint : context.pointOf(located.get(from - 1));
            for (int to = 1; to < size; to++) {
                if (from == to || a == null) {
                    continue;
                }
                TravelEstimate leg = context.leg(a, context.pointOf(located.get(to - 1)));
                if (leg != null) {
                    km[from][to] = leg.distanceKm().doubleValue();
                    minutes[from][to] = leg.travelMinutes();
                }
            }
        }

        double departure = minuteOfDay(context.departure().atZoneSameInstant(context.zone()).toLocalTime());
        VrpProblem.Vehicle vehicle = new VrpProblem.Vehicle("trip", new int[0], departure, Double.MAX_VALUE, Set.of());
        List<VrpProblem.Job> jobs = new ArrayList<>();
        Map<UUID, TripStop> stops = stopsByDestination(trip);
        for (int index = 0; index < located.size(); index++) {
            UUID destination = located.get(index);
            TripStop stop = stops.get(destination);
            jobs.add(new VrpProblem.Job(destination.toString(), index + 1, new int[0],
                    context.serviceMinutes().getOrDefault(destination, 0),
                    stop.serviceWindowStart() == null ? null : minuteOfDay(stop.serviceWindowStart()),
                    stop.serviceWindowEnd() == null ? null : minuteOfDay(stop.serviceWindowEnd()), Set.of()));
        }
        VrpSolution solution = optimizer.solve(
                new VrpProblem(0, km, minutes, List.of(vehicle), jobs, properties.settings()));

        LinkedHashSet<UUID> order = new LinkedHashSet<>();
        solution.routes().forEach(route -> route.jobIds().forEach(id -> order.add(UUID.fromString(id))));
        order.addAll(located);   // anything the solver left out keeps its place behind - never dropped
        order.addAll(unlocated);
        return List.copyOf(order);
    }

    /** Fewer missed windows wins; then fewer kilometres; a tie keeps what the planner has. */
    private static boolean isBetter(Plan candidate, Plan current) {
        if (candidate.windowViolations() != current.windowViolations()) {
            return candidate.windowViolations() < current.windowViolations();
        }
        return candidate.distanceKm().compareTo(current.distanceKm().subtract(new BigDecimal("0.001"))) < 0;
    }

    // --- the measuring ---------------------------------------------------------------------

    /**
     * Everything one trip's orders are measured against: its origin, its stops' places and service
     * times, the zone its windows are written in, its departure, and every leg between its located
     * places - asked of {@link RoutingPort} once, as one matrix.
     */
    private Context context(CompanyScope scope, Trip trip) {
        UUID originId = planningRunRepository.findByIdAndCompanyId(trip.planningRunId(), scope.companyId())
                .map(PlanningRun::originId).orElse(null);
        Set<UUID> destinationIds = trip.stops().stream().map(TripStop::destinationId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<UUID, MasterReference> destinations = destinationIds.isEmpty() ? Map.of()
                : destinationLookupPort.findAllInCompany(destinationIds, scope.companyId());
        MasterReference origin = originId == null ? null
                : originLookupPort.findAllInCompany(Set.of(originId), scope.companyId()).get(originId);
        Map<UUID, Integer> serviceMinutes = destinationIds.isEmpty() ? Map.of()
                : stopServicePort.findServiceMinutes(destinationIds, scope.companyId());

        ZoneId zone = trip.stops().isEmpty() ? zoneOf(scope)
                : timeZonePort.findTimeZone(trip.stops().getFirst().destinationId(), scope.companyId())
                        .map(ZoneId::of).orElseGet(() -> zoneOf(scope));
        boolean assumed = trip.plannedDepartureAt() == null;
        OffsetDateTime departure = assumed
                ? trip.planningDate().atTime(PlanningShift.DEFAULT_DEPARTURE).atZone(zone).toOffsetDateTime()
                : trip.plannedDepartureAt();

        List<GeoPoint> points = new ArrayList<>();
        GeoPoint originPoint = origin == null ? null : GeoPoint.of(origin.latitude(), origin.longitude());
        if (originPoint != null) {
            points.add(originPoint);
        }
        destinations.values().forEach(place -> {
            GeoPoint point = GeoPoint.of(place.latitude(), place.longitude());
            if (point != null && !points.contains(point)) {
                points.add(point);
            }
        });
        Map<RoutingPort.Leg, TravelEstimate> legs = points.size() < 2 ? Map.of()
                : routingPort.matrix(scope.companyId(), points, points);

        Place originPlace = origin == null ? null
                : new Place(origin.id(), origin.code(), origin.name(), origin.latitude(), origin.longitude());
        return new Context(originPlace, originPoint, destinations, stopsByDestination(trip), serviceMinutes, zone,
                departure, assumed, legs);
    }

    private record Context(Place origin, GeoPoint originPoint, Map<UUID, MasterReference> destinations,
            Map<UUID, TripStop> stops, Map<UUID, Integer> serviceMinutes, ZoneId zone, OffsetDateTime departure,
            boolean departureAssumed, Map<RoutingPort.Leg, TravelEstimate> legs) {

        GeoPoint pointOf(UUID destinationId) {
            MasterReference place = destinations.get(destinationId);
            return place == null ? null : GeoPoint.of(place.latitude(), place.longitude());
        }

        /** The leg, a zero for two stops at the same coordinates, or null when it was not measured. */
        TravelEstimate leg(GeoPoint from, GeoPoint to) {
            if (from == null || to == null) {
                return null;
            }
            if (from.equals(to)) {
                return TravelEstimate.computed(BigDecimal.ZERO, Duration.ZERO, "SAME_PLACE",
                        com.ebim.tms.shared.reference.RoutingSource.PROVIDER, departure);
            }
            return legs.get(new RoutingPort.Leg(from, to));
        }

        String provenance() {
            if (legs.isEmpty()) {
                return "NONE";
            }
            return legs.values().stream().anyMatch(TravelEstimate::isEstimated) ? "ESTIMATE" : "ROAD";
        }

        String provider() {
            return legs.values().stream().map(TravelEstimate::provider).filter(java.util.Objects::nonNull)
                    .findFirst().orElse(null);
        }

        /** Drives {@code order} from the origin and schedules it the way {@code StopEtaService} would. */
        Plan evaluate(List<UUID> order) {
            List<StopScheduleEngine.Leg> scheduleLegs = new ArrayList<>(order.size());
            List<BigDecimal> legKm = new ArrayList<>(order.size());
            List<Long> legMinutes = new ArrayList<>(order.size());
            BigDecimal km = BigDecimal.ZERO;
            long driving = 0;
            GeoPoint from = originPoint;
            int sequence = 1;
            for (UUID destinationId : order) {
                GeoPoint to = pointOf(destinationId);
                TravelEstimate leg = leg(from, to);
                if (leg != null) {
                    km = km.add(leg.distanceKm());
                    driving += leg.travelMinutes();
                }
                legKm.add(leg == null ? null : leg.distanceKm());
                legMinutes.add(leg == null ? null : leg.travelMinutes());
                TripStop stop = stops.get(destinationId);
                scheduleLegs.add(new StopScheduleEngine.Leg(sequence++,
                        leg == null ? null : leg.travelMinutes(),
                        leg == null ? null : leg.isEstimated() ? EtaSource.FALLBACK : EtaSource.MEASURED_ROUTE,
                        serviceMinutes.getOrDefault(destinationId, 0),
                        stop == null ? null : stop.serviceWindowStart(),
                        stop == null ? null : stop.serviceWindowEnd()));
                if (to != null) {
                    from = to;
                }
            }

            List<StopSchedule> schedule = StopScheduleEngine.schedule(departure, zone, scheduleLegs);
            List<Stop> stopViews = new ArrayList<>(order.size());
            int violations = 0;
            int unscheduled = 0;
            OffsetDateTime end = null;
            for (int index = 0; index < order.size(); index++) {
                UUID destinationId = order.get(index);
                MasterReference place = destinations.get(destinationId);
                TripStop stop = stops.get(destinationId);
                StopSchedule slot = schedule.get(index);
                if (slot.missesWindow()) {
                    violations++;
                }
                if (!slot.isScheduled()) {
                    unscheduled++;
                } else {
                    end = slot.departureAt();
                }
                stopViews.add(new Stop(index + 1, destinationId,
                        place == null ? null : place.code(), place == null ? null : place.name(),
                        place == null ? null : place.latitude(), place == null ? null : place.longitude(),
                        stop == null ? null : stop.serviceWindowStart(), stop == null ? null : stop.serviceWindowEnd(),
                        legKm.get(index), legMinutes.get(index), slot.arrivalAt(), slot.departureAt(),
                        slot.waitMinutes(), slot.missesWindow()));
            }
            long total = end == null ? 0 : Duration.between(departure, end).toMinutes();
            return new Plan(order, km.setScale(3, RoundingMode.HALF_UP), driving, total, violations, unscheduled,
                    stopViews);
        }
    }

    private SequenceOptimizationView view(Trip trip, Context context, Plan current, Plan proposed, String algorithm,
            boolean improved) {
        BigDecimal savingsKm = current.distanceKm().subtract(proposed.distanceKm()).setScale(3, RoundingMode.HALF_UP);
        BigDecimal savingsPercent = current.distanceKm().signum() == 0 ? BigDecimal.ZERO
                : savingsKm.multiply(BigDecimal.valueOf(100)).divide(current.distanceKm(), 1, RoundingMode.HALF_UP);
        boolean applicable = RESEQUENCEABLE.contains(trip.status()) && trip.stops().size() >= 2;
        String reason = applicable ? null
                : !RESEQUENCEABLE.contains(trip.status())
                        ? "The shipment is " + trip.status() + ": its stop order can no longer be changed."
                        : "The shipment has fewer than two stops: there is nothing to reorder.";
        int unlocated = (int) current.destinationIds().stream().filter(id -> context.pointOf(id) == null).count();
        LastChange last = trip.sequenceSource() == null ? null
                : new LastChange(trip.sequenceSource(), trip.sequenceChangedAt(), trip.sequenceBaselineKm(),
                        trip.sequenceResultKm());
        return new SequenceOptimizationView(trip.id(), trip.shipmentNumber(), trip.version(), trip.status().name(),
                applicable, reason, algorithm, context.provenance(), context.provider(), context.departure(),
                context.departureAssumed(), context.origin(), current, proposed, savingsKm, savingsPercent,
                current.totalMinutes() - proposed.totalMinutes(), improved, unlocated, last);
    }

    // --- helpers ---------------------------------------------------------------------------

    private Trip requireTrip(CompanyScope scope, UUID tripId) {
        return tripRepository.findByIdAndCompanyId(tripId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Trip " + tripId + " was not found."));
    }

    private static List<UUID> currentOrder(Trip trip) {
        return trip.stops().stream()
                .sorted(java.util.Comparator.comparingInt(TripStop::sequence))
                .map(TripStop::destinationId)
                .toList();
    }

    private static Map<UUID, TripStop> stopsByDestination(Trip trip) {
        Map<UUID, TripStop> stops = new HashMap<>();
        trip.stops().forEach(stop -> stops.put(stop.destinationId(), stop));
        return stops;
    }

    /** The same rule {@code TripService.reorderStops} states: exactly the current stops, once each. */
    private static void requireSameStops(Trip trip, List<UUID> submitted) {
        Set<UUID> current = trip.stops().stream().map(TripStop::destinationId).collect(Collectors.toSet());
        if (submitted.size() != new HashSet<>(submitted).size()) {
            throw new InvalidRequestException("destinationIds must not repeat a destination.");
        }
        if (submitted.size() != current.size() || !current.containsAll(submitted)) {
            throw new InvalidRequestException("destinationIds must contain exactly the destinations this trip"
                    + " currently stops at (" + current.size() + ").");
        }
    }

    private static ZoneId zoneOf(CompanyScope scope) {
        return Optional.ofNullable(scope.timeZone()).map(ZoneId::of).orElse(ZoneId.of("UTC"));
    }

    private static double minuteOfDay(LocalTime time) {
        return time.toSecondOfDay() / 60.0;
    }
}
