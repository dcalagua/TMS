package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.EnRoutePlanner.StopState;
import com.ebim.tms.planning.application.InsertionOptionsView.BlockedReason;
import com.ebim.tms.planning.application.InsertionOptionsView.NotEligibleReason;
import com.ebim.tms.planning.application.SequenceOptimizationView.Place;
import com.ebim.tms.planning.application.SequenceOptimizationView.Plan;
import com.ebim.tms.planning.application.SequenceOptimizationView.Provenance;
import com.ebim.tms.planning.application.UrgentInsertionPlanner.Insertion;
import com.ebim.tms.planning.application.port.PlanningRunStorePort;
import com.ebim.tms.planning.application.port.TripStorePort;
import com.ebim.tms.planning.domain.PlanningRun;
import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.reference.DestinationLookupPort;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.LatestPositionPort;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.OrderAllocation;
import com.ebim.tms.shared.reference.OrderAmounts;
import com.ebim.tms.shared.reference.OrderPlanningPort;
import com.ebim.tms.shared.reference.PlannableOrder;
import com.ebim.tms.shared.reference.ReportedPosition;
import com.ebim.tms.shared.reference.VehicleCapacityReference;
import com.ebim.tms.shared.reference.VehicleLookupPort;
import com.ebim.tms.shared.security.CompanyScope;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * «Pedido urgente» (ADR-037): which of today's trips could still take an order released for today,
 * ranked by what it would cost them, and the insertion of the order into the one a person chooses.
 *
 * <h2>Measuring</h2>
 *
 * <p>Today's trips from the order's origin are short-listed by straight-line distance from anything
 * they touch (origin, stops, the vehicle's last position) to the order's destination, and the closest
 * {@code tms.planning.dynamic.max-candidate-trips} are measured: every position the order may take,
 * the whole remaining route re-scheduled from where the vehicle is now (ADR-011 engine, ADR-010 port).
 * Capacity is ADR-022's - the live vehicle on a draft, the frozen snapshot on a committed trip, each
 * re-stacked for the vehicle's height.
 *
 * <h2>Applying</h2>
 *
 * <p>Through {@link TripService#insertUrgentOrder}, i.e. the assignment rules, the order ledger, the
 * stop list and the audit every assignment goes through, plus {@link UrgentInsertionPolicy}. Then, on
 * the road: the pending stops' ETAs are re-stamped from where the vehicle is, the customers whose ETA
 * moved hear it (ADR-032), and the driver reads in the chat where the new stop is.
 */
@Service
public class UrgentInsertionService {

    static final String INSERTION_METRIC = "tms.planning.urgent_insertions";


    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH:mm");
    private static final int MAX_TRIPS_OF_A_DAY = 1000;

    private final TripStorePort tripStore;
    private final PlanningRunStorePort planningRunStore;
    private final OrderPlanningPort orderPlanningPort;
    private final DestinationLookupPort destinationLookupPort;
    private final VehicleLookupPort vehicleLookupPort;
    private final LatestPositionPort positions;
    private final TripAssignmentService assignments;
    private final RouteFrameLoader frames;
    private final TripService tripService;
    private final StopEtaService stopEtaService;
    private final TripMessageService messages;
    private final ObjectProvider<CustomerNoticeTrigger> customerNotices;
    private final DynamicPlanningProperties properties;
    private final MeterRegistry meterRegistry;

    @SuppressWarnings("java:S107")
    public UrgentInsertionService(TripStorePort tripStore, PlanningRunStorePort planningRunStore,
            OrderPlanningPort orderPlanningPort, DestinationLookupPort destinationLookupPort,
            VehicleLookupPort vehicleLookupPort, LatestPositionPort positions, TripAssignmentService assignments,
            RouteFrameLoader frames, TripService tripService, StopEtaService stopEtaService,
            TripMessageService messages, ObjectProvider<CustomerNoticeTrigger> customerNotices,
            DynamicPlanningProperties properties, MeterRegistry meterRegistry) {
        this.tripStore = tripStore;
        this.planningRunStore = planningRunStore;
        this.orderPlanningPort = orderPlanningPort;
        this.destinationLookupPort = destinationLookupPort;
        this.vehicleLookupPort = vehicleLookupPort;
        this.positions = positions;
        this.assignments = assignments;
        this.frames = frames;
        this.tripService = tripService;
        this.stopEtaService = stopEtaService;
        this.messages = messages;
        this.customerNotices = customerNotices;
        this.properties = properties;
        this.meterRegistry = meterRegistry;
    }

    /** Today's trips that could take the order, cheapest first. Writes nothing. */
    @Transactional(readOnly = true)
    public InsertionOptionsView options(CompanyScope scope, UUID orderId) {
        PlannableOrder order = orderPlanningPort.findAllInCompany(Set.of(orderId), scope.companyId()).get(orderId);
        if (order == null) {
            throw new ResourceNotFoundException("Order " + orderId + " was not found.");
        }
        MasterReference destination = destinationLookupPort
                .findAllInCompany(Set.of(order.destinationId()), scope.companyId()).get(order.destinationId());
        NotEligibleReason notEligible = notEligibleReason(scope, order);
        if (notEligible != null) {
            count("not_eligible");
            return view(order, destination, false, notEligible, 0, 0, List.of());
        }

        List<Trip> candidates = candidatesOf(scope, order);
        List<Trip> measured = shortlist(scope, candidates, destination);
        Map<UUID, VehicleCapacityReference> vehicles = vehiclesOf(scope, measured);
        Map<UUID, PlanningRun> runs = runsOf(scope, measured);

        List<Scored> scored = new ArrayList<>();
        for (Trip trip : measured) {
            scored.add(evaluate(scope, trip, order, vehicles.get(trip.vehicleId()), runs.get(trip.planningRunId())));
        }
        scored.sort(Comparator.comparing(Scored::rankable, UrgentInsertionPlanner.RANKING));
        List<InsertionOptionsView.Option> options = new ArrayList<>(scored.size());
        for (int index = 0; index < scored.size(); index++) {
            options.add(scored.get(index).option(index + 1));
        }
        count(options.stream().anyMatch(InsertionOptionsView.Option::feasible) ? "evaluated" : "no_option");
        return view(order, destination, true, null, candidates.size(), measured.size(), options);
    }

    /**
     * Inserts the order into the chosen trip at the chosen place (or the cheapest one now), and tells
     * whoever needs to know.
     */
    @Transactional
    public TripDetailView apply(CompanyScope scope, UUID orderId, InsertionApplyRequest request) {
        Trip trip = tripStore.findByIdAndCompanyId(request.tripId(), scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found."));
        PlannableOrder order = orderPlanningPort.findAssignable(orderId, scope.companyId())
                .orElseThrow(() -> new InvalidRequestException(
                        "orderId does not reference an order that is ready for planning in this company."));
        boolean onRoad = trip.status() == TripStatus.IN_TRANSIT;
        RouteFrame frame = frames.frame(scope, trip, order.destinationId(), windowOf(order));
        List<StopState> stops = RouteFrameLoader.stopStates(trip);
        int fixedCount = onRoad ? EnRoutePlanner.fixed(stops).size() : 0;
        List<UUID> movable = onRoad ? EnRoutePlanner.pending(stops) : stops.stream().map(StopState::destinationId).toList();

        Insertion cheapest = UrgentInsertionPlanner.cheapest(frame, movable, fixedCount, order.destinationId());
        Insertion chosen = cheapest;
        if (request.position() != null && request.position() != cheapest.position()) {
            if (request.position() <= fixedCount || request.position() > fixedCount + movable.size() + 1) {
                throw new InvalidRequestException("position must be between " + (fixedCount + 1) + " and "
                        + (fixedCount + movable.size() + 1) + ": the stops already reached keep their place.");
            }
            chosen = UrgentInsertionPlanner.at(frame, movable, fixedCount, order.destinationId(), request.position());
        }
        String source = chosen.position() == cheapest.position() ? "OPTIMIZED" : "MANUAL";

        Trip saved = tripService.insertUrgentOrder(scope, trip.id(), orderId, request.version(),
                request.goodsOnBoardDeclared(), chosen.position(), source, chosen.before().distanceKm(),
                chosen.after().distanceKm());

        if (onRoad) {
            OffsetDateTime now = frames.now();
            List<UUID> pendingOrder = chosen.after().destinationIds();
            EnRouteOptimizationService.restamp(saved, frame, pendingOrder, fixedCount + 1, now);
            tripStore.saveAndFlush(saved);
            CustomerNoticeTrigger notices = customerNotices.getIfAvailable();
            if (notices != null) {
                notices.etaRecomputed(scope, saved, frame.schedule(pendingOrder, fixedCount + 1), now);
            }
            messages.officeNotice(scope, saved.id(), "urgent-insertion:" + saved.id() + ":" + orderId,
                    driverMessage(order, chosen, frame.zone()));
            count("applied_on_road");
        } else {
            if (saved.plannedDepartureAt() != null) {
                stopEtaService.recompute(scope, saved.id());
            }
            count(saved.status() == TripStatus.DRAFT ? "applied_draft" : "applied_confirmed");
        }
        return tripService.get(scope, saved.id());
    }

    // --- eligibility and candidates ----------------------------------------------------------

    /** Why the order cannot be inserted today at all, or null. */
    private NotEligibleReason notEligibleReason(CompanyScope scope, PlannableOrder order) {
        if (orderPlanningPort.findAssignable(order.id(), scope.companyId()).isEmpty()) {
            return NotEligibleReason.NOT_RELEASED;
        }
        if (!order.serviceDate().equals(scope.today())) {
            return NotEligibleReason.NOT_TODAY;
        }
        OrderAllocation allocation = orderPlanningPort.allocationsOf(Set.of(order.id()), scope.companyId())
                .getOrDefault(order.id(), new OrderAllocation(OrderAmounts.wholeOf(order), OrderAmounts.NONE));
        return allocation.isFullyAllocated() ? NotEligibleReason.ALREADY_PLANNED : null;
    }

    /** Today's open trips that leave from the order's origin. */
    private List<Trip> candidatesOf(CompanyScope scope, PlannableOrder order) {
        LocalDate today = scope.today();
        List<Trip> trips = tripStore.findByCompanyIdAndPlanningDateAndStatusIn(scope.companyId(), today,
                EnumSet.of(TripStatus.DRAFT, TripStatus.CONFIRMED, TripStatus.READY_FOR_DISPATCH,
                        TripStatus.IN_TRANSIT),
                MAX_TRIPS_OF_A_DAY);
        Map<UUID, PlanningRun> runs = runsOf(scope, trips);
        return trips.stream()
                .filter(trip -> UrgentInsertionPolicy.isCandidate(trip.status()))
                .filter(trip -> {
                    PlanningRun run = runs.get(trip.planningRunId());
                    return run != null && order.originId().equals(run.originId());
                })
                .toList();
    }

    /**
     * The trips worth measuring: the closest to the order's destination by straight line from anything
     * they touch. With no coordinates for the destination, the first ones by shipment number.
     */
    private List<Trip> shortlist(CompanyScope scope, List<Trip> trips, MasterReference destination) {
        int limit = properties.maxCandidateTrips();
        GeoPoint target = destination == null ? null : GeoPoint.of(destination.latitude(), destination.longitude());
        if (target == null || trips.size() <= limit) {
            return trips.stream().sorted(Comparator.comparing(Trip::shipmentNumber)).limit(limit).toList();
        }
        Set<UUID> destinationIds = new HashSet<>();
        trips.forEach(trip -> trip.stops().forEach(stop -> destinationIds.add(stop.destinationId())));
        Map<UUID, MasterReference> places = destinationLookupPort.findAllInCompany(destinationIds, scope.companyId());
        List<UUID> onRoad = trips.stream().filter(trip -> trip.status() == TripStatus.IN_TRANSIT).map(Trip::id).toList();
        Map<UUID, ReportedPosition> latest = onRoad.isEmpty() ? Map.of()
                : positions.latestByTrip(scope.companyId(), onRoad);
        Map<UUID, BigDecimal> closeness = new HashMap<>();
        for (Trip trip : trips) {
            BigDecimal best = null;
            List<GeoPoint> points = new ArrayList<>();
            trip.stops().forEach(stop -> {
                MasterReference place = places.get(stop.destinationId());
                if (place != null) {
                    points.add(GeoPoint.of(place.latitude(), place.longitude()));
                }
            });
            ReportedPosition position = latest.get(trip.id());
            if (position != null) {
                points.add(GeoPoint.of(position.latitude(), position.longitude()));
            }
            for (GeoPoint point : points) {
                if (point != null) {
                    BigDecimal km = point.greatCircleKmTo(target);
                    best = best == null || km.compareTo(best) < 0 ? km : best;
                }
            }
            // A trip with nothing located yet (no stops) is measured from its origin, i.e. last.
            closeness.put(trip.id(), best == null ? BigDecimal.valueOf(Long.MAX_VALUE) : best);
        }
        return trips.stream().sorted(Comparator.comparing((Trip trip) -> closeness.get(trip.id()))
                .thenComparing(Trip::shipmentNumber)).limit(limit).toList();
    }

    // --- one trip ----------------------------------------------------------------------------

    private record Scored(UrgentInsertionPlanner.Rankable rankable, Trip trip, VehicleCapacityReference vehicle,
            BlockedReason blocked, Insertion insertion, String insertAfter, BindingDimension binding,
            BigDecimal usedPercent, BigDecimal truckKm, VehicleStart start, Provenance provenance) {

        InsertionOptionsView.Option option(int rank) {
            boolean onRoad = trip.status() == TripStatus.IN_TRANSIT;
            return new InsertionOptionsView.Option(rank, trip.id(), trip.shipmentNumber(), trip.status(),
                    trip.version(), vehicle == null ? null : vehicle.licensePlate(),
                    vehicle == null ? null : vehicle.carrierName(), onRoad, rankable.feasible(), blocked,
                    UrgentInsertionPolicy.requiresGoodsOnBoard(trip.status()), insertion.position(), insertAfter,
                    insertion.joinsExistingStop(), insertion.addedKm(), insertion.addedMinutes(),
                    insertion.newStop().etaArrivalAt(), insertion.newStop().missesWindow(),
                    insertion.before().windowViolations(), insertion.after().windowViolations(), binding, usedPercent,
                    truckKm, EnRouteOptimizationView.Start.of(start), provenance, insertion.before(),
                    insertion.after());
        }
    }

    private Scored evaluate(CompanyScope scope, Trip trip, PlannableOrder order, VehicleCapacityReference vehicle,
            PlanningRun run) {
        boolean onRoad = trip.status() == TripStatus.IN_TRANSIT;
        RouteFrame frame = frames.frame(scope, trip, order.destinationId(), windowOf(order));
        List<StopState> stops = RouteFrameLoader.stopStates(trip);
        int fixedCount = onRoad ? EnRoutePlanner.fixed(stops).size() : 0;
        List<UUID> movable = onRoad ? EnRoutePlanner.pending(stops) : stops.stream().map(StopState::destinationId).toList();

        BlockedReason blocked = UrgentInsertionPolicy.refusal(trip.status(), true);
        if (blocked == null && trip.isDraft() && (run == null || !run.isDraft())) {
            blocked = BlockedReason.RUN_CLOSED;
        }
        boolean servedAlready = stops.stream().anyMatch(stop -> stop.destinationId().equals(order.destinationId())
                && onRoad && !stop.pending());
        if (blocked == null && servedAlready) {
            blocked = BlockedReason.DESTINATION_ALREADY_SERVED;
        }

        CapacityLimits limits = trip.isDraft() || !trip.hasCapacitySnapshot()
                ? (vehicle == null ? CapacityLimits.unlimited() : CapacityLimits.of(vehicle))
                : CapacityLimits.ofSnapshot(trip);
        OrderAmounts pending = order.pending();
        CapacityLoad load = assignments.currentLoad(trip.id(), scope.companyId(), limits)
                .plus(assignments.sliceLoad(order, pending, scope.companyId(), limits));
        BindingDimension binding = limits.bindingDimension(load);
        BigDecimal usedPercent = usedPercent(limits, load, binding);
        if (blocked == null && !limits.admitsUnitHeight(order.maxUnitHeightM())) {
            blocked = BlockedReason.UNIT_TOO_TALL;
        }
        if (blocked == null && !limits.accommodates(load)) {
            blocked = BlockedReason.CAPACITY;
        }

        Insertion insertion = UrgentInsertionPlanner.cheapest(frame, movable, fixedCount, order.destinationId());
        List<UUID> whole = new ArrayList<>();
        EnRoutePlanner.fixed(stops).forEach(stop -> whole.add(stop.destinationId()));
        whole.addAll(insertion.after().destinationIds());
        int index = insertion.position() - 1;
        String insertAfter = null;
        if (index > 0 && index - 1 < whole.size()) {
            MasterReference previous = frame.place(whole.get(index - 1));
            insertAfter = previous == null ? null : previous.name();
        }
        GeoPoint target = frame.pointOf(order.destinationId());
        BigDecimal truckKm = frame.start().point() == null || target == null ? null
                : frame.start().point().greatCircleKmTo(target).setScale(1, RoundingMode.HALF_UP);
        boolean measured = frame.provenance() != Provenance.NONE;
        UrgentInsertionPlanner.Rankable rankable = new UrgentInsertionPlanner.Rankable(blocked == null,
                Math.max(0, insertion.newViolations()), measured ? insertion.addedKm() : null,
                measured ? insertion.addedMinutes() : null, usedPercent, truckKm);
        Insertion shown = measured ? insertion : new Insertion(insertion.position(), insertion.joinsExistingStop(),
                insertion.before(), insertion.after(), null, insertion.addedMinutes(), insertion.newStop(),
                insertion.newViolations());
        return new Scored(rankable, trip, vehicle, blocked, shown, insertAfter, binding, usedPercent, truckKm,
                frame.start(), frame.provenance());
    }

    /** The binding dimension's share of its limit after the insertion, in percent; null when unlimited. */
    static BigDecimal usedPercent(CapacityLimits limits, CapacityLoad load, BindingDimension binding) {
        if (binding == null) {
            return null;
        }
        BigDecimal used = switch (binding) {
            case WEIGHT -> load.weightKg();
            case VOLUME -> load.volumeM3();
            case FLOOR -> load.floorAreaM2();
            case HEIGHT -> load.maxStackHeightM();
            case PALLETS -> load.pallets();
        };
        BigDecimal limit = switch (binding) {
            case WEIGHT -> limits.maxWeightKg();
            case VOLUME -> limits.maxVolumeM3();
            case FLOOR -> limits.maxFloorAreaM2();
            case HEIGHT -> limits.maxStackHeightM();
            case PALLETS -> limits.maxPallets();
        };
        if (used == null || limit == null || limit.signum() <= 0) {
            return null;
        }
        return used.multiply(BigDecimal.valueOf(100)).divide(limit, 1, RoundingMode.HALF_UP);
    }

    static RouteFrame.Window windowOf(PlannableOrder order) {
        return new RouteFrame.Window(order.requestedWindowStart(), order.requestedWindowEnd());
    }

    /** What the driver reads: the new stop, where it goes, and when they should be there. */
    static String driverMessage(PlannableOrder order, Insertion insertion, ZoneId zone) {
        SequenceOptimizationView.Stop stop = insertion.newStop();
        StringBuilder text = new StringBuilder("La oficina agregó una parada urgente: ");
        text.append(stop.sequence()).append(". ")
                .append(stop.name() == null ? (stop.code() == null ? "Parada" : stop.code()) : stop.name())
                .append(" (pedido ").append(order.orderNumber());
        if (order.customerName() != null) {
            text.append(", ").append(order.customerName());
        }
        text.append(')');
        if (stop.etaArrivalAt() != null) {
            text.append(" · llegada aprox. ").append(stop.etaArrivalAt().atZoneSameInstant(zone).format(HOUR));
        }
        text.append(". Revisa el nuevo orden de tus paradas.");
        return text.toString();
    }

    // --- lookups -----------------------------------------------------------------------------

    private Map<UUID, PlanningRun> runsOf(CompanyScope scope, List<Trip> trips) {
        Set<UUID> ids = trips.stream().map(Trip::planningRunId).filter(Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return planningRunStore.findAllById(ids).stream()
                .filter(run -> scope.companyId().equals(run.companyId()))
                .collect(Collectors.toMap(PlanningRun::id, Function.identity()));
    }

    private Map<UUID, VehicleCapacityReference> vehiclesOf(CompanyScope scope, List<Trip> trips) {
        Set<UUID> ids = trips.stream().map(Trip::vehicleId).filter(Objects::nonNull).collect(Collectors.toSet());
        return ids.isEmpty() ? Map.of() : vehicleLookupPort.findAllInCompany(ids, scope.companyId());
    }

    private static InsertionOptionsView view(PlannableOrder order, MasterReference destination, boolean eligible,
            NotEligibleReason reason, int considered, int measured, List<InsertionOptionsView.Option> options) {
        Place place = destination == null ? null : new Place(destination.id(), destination.code(), destination.name(),
                destination.latitude(), destination.longitude());
        return new InsertionOptionsView(order.id(), order.orderNumber(), order.customerName(), order.priority(),
                order.serviceDate(), place, order.requestedWindowStart(), order.requestedWindowEnd(),
                order.totalWeightKg(), order.totalVolumeM3(), order.totalPallets(), eligible, reason, considered,
                measured, options);
    }

    private void count(String outcome) {
        Counter.builder(INSERTION_METRIC).tag("outcome", outcome).register(meterRegistry).increment();
    }
}
