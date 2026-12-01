package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.PlanningProposal.ProposedTrip;
import com.ebim.tms.planning.application.PlanningProposal.UnplannedOrder;
import com.ebim.tms.planning.application.PlanningProposal.UnplannedReason;
import com.ebim.tms.planning.domain.PlanningRun;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.planning.infrastructure.PlanningRunRepository;
import com.ebim.tms.planning.infrastructure.TripRepository;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.PageQuery;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditAction;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.audit.AuditAggregateType;
import com.ebim.tms.shared.audit.AuditRecorder;
import com.ebim.tms.shared.reference.DestinationLookupPort;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.RoutingPort;
import com.ebim.tms.shared.reference.OrderPlanningPort;
import com.ebim.tms.shared.reference.OriginLookupPort;
import com.ebim.tms.shared.reference.OrderGeometryProfile;
import com.ebim.tms.shared.reference.PlannableOrder;
import com.ebim.tms.shared.reference.StopServicePort;
import com.ebim.tms.shared.reference.PlannableOrderQuery;
import com.ebim.tms.shared.reference.RouteTemplate;
import com.ebim.tms.shared.reference.RouteTemplateLookupPort;
import com.ebim.tms.shared.reference.ServiceCalendarPort;
import com.ebim.tms.shared.reference.VehicleCapacityReference;
import com.ebim.tms.shared.reference.VehicleLookupPort;
import com.ebim.tms.shared.reference.FleetCompliancePort;
import com.ebim.tms.shared.security.CompanyScope;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Automatic planning, end to end: gather the day's snapshot, ask a {@link PlanningEngine} for a
 * proposal, and write that proposal down as ordinary draft trips.
 *
 * <p>Three decisions define this class.
 *
 * <p><b>It writes through {@code TripService}, never around it.</b> Every proposed trip is created
 * and every proposed order assigned through the same use cases a planner's clicks go through, so
 * capacity limits, vehicle double-booking, stop derivation, the order lifecycle transition and the
 * audit trail all apply unchanged. An engine cannot produce a plan the product would refuse,
 * because the product is what writes it. It also means a proposal that is stale by the time it is
 * applied - an order someone else just took - degrades into that order being reported as
 * unplanned, not into a corrupt trip.
 *
 * <p><b>It never confirms.</b> The output is draft trips on a draft run. A planner reviews, edits
 * and confirms, exactly as with a hand-built plan. Automatic planning that confirmed itself would
 * be a robot dispatching trucks, which is not what anyone asked for.
 *
 * <p><b>Every order is accounted for.</b> Whatever went into the snapshot comes back either on a
 * trip or in {@code unplanned} with a reason, and {@link #assertEveryOrderAccountedFor} checks
 * that rather than trusting the engine. A planner who is told "9 trips created" and finds 40
 * orders quietly left behind has been misled by their own tool.
 */
@Service
public class AutoPlanningService {

    private static final Logger log = LoggerFactory.getLogger(AutoPlanningService.class);

    /**
     * How many eligible orders one automatic plan will look at. Not a page size - a deliberate
     * ceiling: beyond this the answer a planner needs is "split the day", not a proposal built
     * from a truncated backlog they cannot see. Exceeding it is refused rather than silently cut.
     */
    static final int MAX_ORDERS_PER_RUN = 1000;

    private final PlanningRunRepository planningRunRepository;
    private final TripRepository tripRepository;
    private final TripService tripService;
    private final PlanningEngines engines;
    private final PlanningTravelResolver travelResolver;
    private final DestinationLookupPort destinationLookupPort;
    private final OriginLookupPort originLookupPort;
    private final OrderPlanningPort orderPlanningPort;
    private final VehicleLookupPort vehicleLookupPort;
    private final RouteTemplateLookupPort routeTemplateLookupPort;
    private final ServiceCalendarPort serviceCalendarPort;
    private final AuditActorProvider auditActorProvider;
    private final AuditRecorder auditRecorder;

    private final ProposalPricer proposalPricer;
    private final FleetCompliancePort fleetCompliancePort;
    /** Each destination's service time: what a stop costs the shift besides the drive to it. */
    private final StopServicePort stopServicePort;

    public AutoPlanningService(PlanningRunRepository planningRunRepository, TripRepository tripRepository,
            TripService tripService, PlanningEngines engines, RoutingPort routingPort,
            DestinationLookupPort destinationLookupPort, OriginLookupPort originLookupPort,
            OrderPlanningPort orderPlanningPort,
            VehicleLookupPort vehicleLookupPort, RouteTemplateLookupPort routeTemplateLookupPort,
            ServiceCalendarPort serviceCalendarPort, ProposalPricer proposalPricer,
            AuditActorProvider auditActorProvider,
            AuditRecorder auditRecorder, FleetCompliancePort fleetCompliancePort, StopServicePort stopServicePort) {
        this.fleetCompliancePort = fleetCompliancePort;
        this.stopServicePort = stopServicePort;
        this.proposalPricer = proposalPricer;
        this.planningRunRepository = planningRunRepository;
        this.tripRepository = tripRepository;
        this.tripService = tripService;
        this.engines = engines;
        // One resolver for automatic planning, the engine comparison and the fleet simulator, so the
        // three cannot measure the same day differently (ADR-034 scale addendum).
        this.travelResolver = new PlanningTravelResolver(routingPort);
        this.destinationLookupPort = destinationLookupPort;
        this.originLookupPort = originLookupPort;
        this.orderPlanningPort = orderPlanningPort;
        this.vehicleLookupPort = vehicleLookupPort;
        this.routeTemplateLookupPort = routeTemplateLookupPort;
        this.serviceCalendarPort = serviceCalendarPort;
        this.auditActorProvider = auditActorProvider;
        this.auditRecorder = auditRecorder;
    }

    /**
     * Proposes without writing anything. Same snapshot, same engine, same result as {@link #apply}
     * would produce - a preview a planner can look at before committing to it.
     *
     * <p>"Without writing anything" includes the routing cache. {@link #resolveTravel} calls
     * {@link RoutingPort#matrix}, which joins this read-only transaction; routing detects that and
     * computes the legs it has not cached without storing them, instead of inserting into a
     * {@code READ ONLY} connection and aborting the preview on the first cold leg (see
     * {@code RoutingService.store}). A preview therefore never warms the cache - {@link #apply} does.
     */
    @Transactional(readOnly = true)
    public AutoPlanView preview(CompanyScope scope, UUID runId, String engineName) {
        PlanningRun run = requireDraftRun(scope, runId);
        Snapshot snapshot = snapshot(scope, run);
        PlanningProposal proposal = propose(scope, snapshot, engines.select(engineName));
        return AutoPlanView.preview(proposal, snapshot.display());
    }

    /**
     * Proposes and writes the proposal as draft trips on the run.
     *
     * @param request carries the run's version, so a plan is never attached to a run someone else
     *                has just confirmed or cancelled - the same guard every other planning write
     *                uses
     */
    @Transactional
    public AutoPlanView apply(CompanyScope scope, UUID runId, PlanningActionRequest request) {
        PlanningRun run = requireDraftRun(scope, runId);
        if (request.version() != null && request.version() != run.version()) {
            throw new ConflictException("This planning run has changed since it was loaded. Reload and try again.");
        }

        Snapshot snapshot = snapshot(scope, run);
        PlanningProposal proposal = propose(scope, snapshot, engines.select(request.engine()));
        if (proposal.trips().isEmpty()) {
            return AutoPlanView.applied(proposal, List.of(), snapshot.display());
        }

        // The actor is resolved once and up front: a proposal that turned out to be unwritable
        // should fail before any trip exists, not after three of them do.
        auditActorProvider.requireAppUserId();

        List<TripDetailView> created = new ArrayList<>();
        List<ProposedTrip> applied = new ArrayList<>();
        List<UnplannedOrder> rejected = new ArrayList<>();
        for (ProposedTrip proposed : proposal.trips()) {
            TripDetailView trip = tripService.create(scope, run.id(),
                    new TripCreateRequest(proposed.vehicleId(), null, run.version()));
            UUID tripId = trip.trip().id();
            List<UUID> accepted = new ArrayList<>();
            for (UUID orderId : proposed.orderIds()) {
                try {
                    trip = tripService.assignOrder(scope, tripId, new AssignOrderRequest(orderId));
                    accepted.add(orderId);
                } catch (InvalidRequestException | ConflictException refused) {
                    // The snapshot was taken a moment ago and another planner may have moved
                    // faster. That is a report, not a failure: the trip keeps what it did get,
                    // and the order stays in the pool with a reason attached.
                    log.info("auto-plan: order {} refused on trip {}: {}",
                            orderId, tripId, refused.getMessage());
                    rejected.add(new UnplannedOrder(orderId, snapshot.orderNumbers().get(orderId),
                            UnplannedReason.TAKEN_WHILE_PLANNING));
                }
            }
            if (accepted.isEmpty()) {
                // Every order this load was built from went elsewhere while we were writing it.
                // What is left is a draft trip with nothing on it that still holds its vehicle
                // for the day - so the next run would be told the fleet is busy, by a trip that
                // exists only because this one failed. Cancelled through the same use case a
                // planner's own delete goes through, which is what releases the booking.
                log.info("auto-plan: trip {} kept no orders and was cancelled", tripId);
                tripService.cancel(scope, tripId, new PlanningActionRequest(trip.trip().version(),
                        "Automatic planning: every order on this trip was taken before it could be assigned."));
                continue;
            }
            applied.add(new ProposedTrip(proposed.vehicleId(), proposed.routeId(), accepted,
                    trip.stops().stream().map(TripStopView::destinationId).toList(), proposed.bindingDimension()));
            created.add(trip);
        }

        auditRecorder.record(scope, AuditAggregateType.PLANNING_RUN, run.id(), AuditAction.AUTO_PLAN,
                Map.of("engine", proposal.engine(),
                        "tripsCreated", String.valueOf(created.size()),
                        "ordersConsidered", String.valueOf(snapshot.orderNumbers().size())));

        // Built from `applied`, never from `proposal.trips()`. The proposal is what we intended;
        // once it has been written, the only honest report is what the writes actually achieved.
        // Reusing the proposal here is how an order that was refused ends up listed on a trip and
        // in `unplanned` at the same time - the planner sees it as handled, and it is not.
        List<UnplannedOrder> unplanned = new ArrayList<>(proposal.unplanned());
        unplanned.addAll(rejected);
        PlanningProposal outcome = new PlanningProposal(proposal.engine(), applied, unplanned);
        assertEveryOrderAccountedFor(snapshot, outcome);
        return AutoPlanView.applied(outcome, created, snapshot.display());
    }

    // --- engine comparison (ADR-034) ---------------------------------------------------------

    /**
     * Runs several engines on the same snapshot and measures every proposal with one ruler
     * ({@link ProposalMeter}). Writes nothing. With no names given, every registered engine.
     *
     * <p>The orders the calendar excluded before any engine ran are counted as unplanned in every
     * row alike, so the rows add up to the same day.
     */
    @Transactional(readOnly = true)
    public AutoPlanComparisonView compare(CompanyScope scope, UUID runId, List<String> engineNames) {
        PlanningRun run = requireDraftRun(scope, runId);
        Snapshot snapshot = snapshot(scope, run);
        List<String> names = engineNames == null || engineNames.isEmpty()
                ? engines.availableNames()
                : engineNames.stream().map(String::trim).filter(name -> !name.isEmpty()).distinct().toList();

        Map<String, PlanningKpis> measured = new LinkedHashMap<>();
        for (String name : names) {
            PlanningEngine engine = engines.select(name);
            PlanningProposal proposal = engine.plan(snapshot.input());
            measured.put(engine.name(), ProposalMeter.measure(snapshot.input(), proposal.trips(),
                    proposal.unplanned().size() + snapshot.excludedByCalendar().size()));
        }

        String baseline = measured.containsKey(HeuristicPlanningEngine.NAME)
                ? HeuristicPlanningEngine.NAME : measured.keySet().stream().findFirst().orElse(null);
        java.math.BigDecimal baselineKm = baseline == null ? null : measured.get(baseline).totalDistanceKm();
        List<AutoPlanComparisonView.Row> rows = new ArrayList<>();
        measured.forEach((name, kpis) -> rows.add(new AutoPlanComparisonView.Row(name, kpis.trips(), kpis.vehicles(),
                kpis.plannedOrders(), kpis.unplannedOrders(), kpis.lateOrders(), kpis.totalDistanceKm(),
                kpis.totalDurationMinutes(), kpis.weightUtilizationPercent(), kpis.volumeUtilizationPercent(),
                kpis.distanceEstimated(),
                name.equals(baseline) || baselineKm == null || baselineKm.signum() == 0 ? null
                        : baselineKm.subtract(kpis.totalDistanceKm()).multiply(java.math.BigDecimal.valueOf(100))
                                .divide(baselineKm, 1, java.math.RoundingMode.HALF_UP))));
        return new AutoPlanComparisonView(baseline, rows);
    }

    // --- snapshot -------------------------------------------------------------------------

    /**
     * Everything the engine may see, plus the display names the view needs. Built once so preview
     * and apply cannot disagree about what the day looked like.
     */
    private record Snapshot(PlanningInput input, List<UnplannedOrder> excludedByCalendar,
            Map<UUID, String> orderNumbers, Map<UUID, String> vehicleCodes, Map<UUID, MasterReference> places) {

        /** What the view resolves ids against: names, codes and the places already looked up. */
        AutoPlanView.Display display() {
            return new AutoPlanView.Display(orderNumbers, vehicleCodes, places, input.originId(), input.orders());
        }
    }

    private Snapshot snapshot(CompanyScope scope, PlanningRun run) {
        return snapshot(scope, run, Set.of());
    }

    private Snapshot snapshot(CompanyScope scope, PlanningRun run, Set<UUID> extraDepots) {
        List<PlannableOrder> eligible = loadEligibleOrders(scope, run);
        List<VehicleCapacityReference> vehicles = loadFreeVehicles(scope, run);
        List<RouteTemplate> routes =
                routeTemplateLookupPort.findActiveByOriginInCompany(run.originId(), scope.companyId());

        Set<UUID> destinations =
                eligible.stream().map(PlannableOrder::destinationId).collect(Collectors.toSet());
        Set<UUID> serviceable =
                serviceCalendarPort.serviceableOn(destinations, run.planningDate(), scope.companyId());
        // ADR-014 section 5 (approved 2026-09-27): the route's own frequency must also run that day,
        // where exactly one route resolves. Released over the calendar (FREQUENCY_OVERRIDE) is a
        // human decision for manual assignment, never a choice automatic planning makes.
        Set<UUID> idleByRoute = serviceCalendarPort.idleByRouteOn(
                run.originId(), destinations, run.planningDate(), scope.companyId());

        List<PlannableOrder> plannable = new ArrayList<>();
        List<UnplannedOrder> excluded = new ArrayList<>();
        for (PlannableOrder order : eligible) {
            if (serviceable.contains(order.destinationId()) && !idleByRoute.contains(order.destinationId())) {
                plannable.add(order);
            } else {
                excluded.add(new UnplannedOrder(order.id(), order.orderNumber(),
                        UnplannedReason.NOT_SERVICEABLE_ON_DATE));
            }
        }

        Map<UUID, String> orderNumbers = new LinkedHashMap<>();
        eligible.forEach(order -> orderNumbers.put(order.id(), order.orderNumber()));
        Map<UUID, String> vehicleCodes = new LinkedHashMap<>();
        vehicles.forEach(vehicle -> vehicleCodes.put(vehicle.id(), vehicle.code()));

        // Distances resolved once, here, and handed to the engine as data (JOB 05). The engine
        // stays a pure function of its input, which is what makes a proposal reproducible - see
        // TravelMatrix. An engine that ignores them, like HEURISTIC_V1, simply does not look.
        Map<UUID, MasterReference> places = resolvePlaces(scope, run, plannable, extraDepots);
        TravelMatrix travel = resolveTravel(scope, run, plannable, places, extraDepots);
        // Each stop's own service time (the location's `service_time_minutes`). Left empty, every stop
        // cost the shift nothing: a market of fifteen stalls "fit" anywhere and a truck took sixty
        // stops in a day no driver could serve.
        Set<UUID> stopIds = plannable.stream().map(PlannableOrder::destinationId).collect(Collectors.toSet());
        Map<UUID, Integer> serviceMinutes = stopIds.isEmpty() ? Map.of()
                : stopServicePort.findServiceMinutes(stopIds, scope.companyId());

        // ADR-022 section 5: the orders with a measured line, in one query, so the engine re-stacks
        // each for the height of the vehicle it tries instead of judging it on the reference height.
        Set<UUID> geometric = plannable.stream().filter(order -> order.maxStackHeightM() != null)
                .map(PlannableOrder::id).collect(Collectors.toSet());
        Map<UUID, OrderGeometryProfile> geometry = geometric.isEmpty() ? Map.of()
                : orderPlanningPort.geometryProfilesOf(geometric, scope.companyId());

        PlanningInput input = new PlanningInput(run.originId(), run.planningDate(), plannable, vehicles, routes,
                travel, serviceMinutes, PlanningShift.DEFAULT, geometry);
        return new Snapshot(input, excluded, orderNumbers, vehicleCodes, places);
    }

    /** The origin and every destination of the day, in one batched lookup each. */
    private Map<UUID, MasterReference> resolvePlaces(CompanyScope scope, PlanningRun run,
            List<PlannableOrder> plannable, Set<UUID> extraDepots) {
        Map<UUID, MasterReference> places = new LinkedHashMap<>();
        Set<UUID> depots = new java.util.LinkedHashSet<>();
        depots.add(run.originId());
        depots.addAll(extraDepots);
        places.putAll(originLookupPort.findAllInCompany(depots, scope.companyId()));
        Set<UUID> destinationIds =
                plannable.stream().map(PlannableOrder::destinationId).collect(Collectors.toSet());
        if (!destinationIds.isEmpty()) {
            places.putAll(destinationLookupPort.findAllInCompany(destinationIds, scope.companyId()));
        }
        return places;
    }

    /**
     * Every leg the engine could need: origin (and any extra depot) to each destination, and each
     * destination to every other - asked as one matrix through {@link PlanningTravelResolver}.
     *
     * <p>Places with no coordinates are absent and every distance-aware decision degrades to the
     * behaviour it had before V38. A day is no longer planned without distances because it is
     * large: routing answers every leg (beyond its budget with the local estimate, marked FALLBACK)
     * and the resolver fills any leg still missing the same way (ADR-034 scale addendum). Only a
     * leg nobody can even estimate makes the day fall back to no distances, as before - a half
     * matrix is still worse than none, because an absent leg reads as zero kilometres.
     */
    private TravelMatrix resolveTravel(CompanyScope scope, PlanningRun run, List<PlannableOrder> plannable,
            Map<UUID, MasterReference> places, Set<UUID> extraDepots) {
        List<UUID> ids = new ArrayList<>();
        ids.add(run.originId());
        ids.addAll(extraDepots);
        plannable.stream().map(PlannableOrder::destinationId).distinct().forEach(ids::add);
        return travelResolver.resolve(scope.companyId(), ids, places);
    }

    // --- the fleet simulator's day (ADR-040) -----------------------------------------------------

    /**
     * The day a fleet simulation starts from: the run's eligible, serviceable orders, its free
     * fleet, and a travel matrix that also covers {@code extraDepots} (a second warehouse the
     * simulator may try). Writes nothing.
     *
     * @param excludedByCalendar orders the calendar keeps off this date in every scenario alike
     * @param places             the run's origin, the extra depots and every destination, as resolved
     */
    public record SimulationDay(PlanningInput input, int excludedByCalendar, Map<UUID, MasterReference> places) {
    }

    @Transactional(readOnly = true)
    public SimulationDay simulationDay(CompanyScope scope, UUID runId, Set<UUID> extraDepots) {
        PlanningRun run = requireDraftRun(scope, runId);
        Snapshot snapshot = snapshot(scope, run, extraDepots == null ? Set.of() : extraDepots);
        return new SimulationDay(snapshot.input(), snapshot.excludedByCalendar().size(), snapshot.places());
    }

    private PlanningProposal propose(CompanyScope scope, Snapshot snapshot, PlanningEngine engine) {
        PlanningProposal proposal = engine.plan(snapshot.input());
        List<UnplannedOrder> unplanned = new ArrayList<>(snapshot.excludedByCalendar());
        unplanned.addAll(proposal.unplanned());
        // The calendar exclusions join the engine's own list, so the KPI block's unplanned count
        // is the whole truth about the day rather than only the part the engine touched.
        PlanningKpis kpis = new PlanningKpis(
                proposal.kpis().trips(), proposal.kpis().vehicles(), proposal.kpis().plannedOrders(),
                unplanned.size(), proposal.kpis().lateOrders(), proposal.kpis().totalDistanceKm(),
                proposal.kpis().totalDurationMinutes(), proposal.kpis().weightUtilizationPercent(),
                proposal.kpis().volumeUtilizationPercent(), proposal.kpis().palletUtilizationPercent(),
                proposal.kpis().distanceEstimated(), proposal.kpis().totalCost())
                // JOB 11, debt D1: the engines compute everything but the price, because pricing
                // needs a rate card and an engine must stay a pure function of its input. The
                // quote happens here, once, against the proposal the engine actually produced.
                .pricedWith(proposalPricer.price(scope.companyId(), snapshot.input(), proposal.trips()));
        PlanningProposal complete = new PlanningProposal(proposal.engine(), proposal.trips(), unplanned, kpis);
        assertEveryOrderAccountedFor(snapshot, complete);
        return complete;
    }

    /**
     * Every order in the snapshot is on a proposed trip or in the unplanned list - never neither,
     * never both. A silent leak here is the failure mode that matters: the planner sees a plausible
     * plan and finds the missing orders when the trucks have gone.
     */
    private static void assertEveryOrderAccountedFor(Snapshot snapshot, PlanningProposal proposal) {
        Set<UUID> planned = proposal.trips().stream()
                .flatMap(trip -> trip.orderIds().stream())
                .collect(Collectors.toSet());
        Set<UUID> reported = proposal.unplanned().stream()
                .map(UnplannedOrder::orderId)
                .collect(Collectors.toSet());

        for (UUID orderId : snapshot.orderNumbers().keySet()) {
            boolean isPlanned = planned.contains(orderId);
            if (isPlanned == reported.contains(orderId)) {
                throw new IllegalStateException("automatic planning with engine " + proposal.engine()
                        + " left order " + orderId
                        + (isPlanned ? " both planned and unplanned" : " neither planned nor reported"));
            }
        }
    }

    /**
     * The run's eligible backlog: orders ready for planning, from this origin, for this date.
     * Read in pages of {@link PageQuery}'s maximum rather than one huge query, and refused above
     * {@link #MAX_ORDERS_PER_RUN} rather than truncated - a proposal built from a backlog the
     * planner cannot see the end of is worse than no proposal.
     */
    private List<PlannableOrder> loadEligibleOrders(CompanyScope scope, PlanningRun run) {
        PlannableOrderQuery query = new PlannableOrderQuery(
                scope.companyId(), run.originId(), null, run.planningDate(), null);

        List<PlannableOrder> all = new ArrayList<>();
        int page = 0;
        while (true) {
            PageResponse<PlannableOrder> slice =
                    orderPlanningPort.searchAssignable(query, new PageQuery(page, PageQuery.MAX_SIZE, null));
            all.addAll(slice.content());
            if (all.size() > MAX_ORDERS_PER_RUN) {
                throw new InvalidRequestException("This planning run has more than " + MAX_ORDERS_PER_RUN
                        + " eligible orders. Narrow the day with additional planning runs, or plan by hand.");
            }
            if (slice.content().isEmpty() || all.size() >= slice.totalElements()) {
                return all;
            }
            page++;
        }
    }

    /**
     * The vehicles a proposal may use: assignable in fleet's sense, and not already committed to
     * another trip on this planning date. Filtering here rather than letting {@code TripService}
     * refuse them keeps the engine's arithmetic honest - a fleet that includes trucks it cannot
     * have would make it report "no vehicle available" for orders that in fact had no chance.
     */
    private List<VehicleCapacityReference> loadFreeVehicles(CompanyScope scope, PlanningRun run) {
        return vehicleLookupPort.findAssignableInCompany(scope.companyId()).stream()
                .filter(vehicle -> !tripRepository.existsByCompanyIdAndVehicleIdAndPlanningDateAndStatusNot(
                        scope.companyId(), vehicle.id(), run.planningDate(), TripStatus.CANCELLED))
                // V72: a truck whose blocking paper has expired by the planning date would be refused by
                // TripService when the proposal is applied - so it is not offered to the engine at all.
                .filter(vehicle -> fleetCompliancePort
                        .blockingFor(scope.companyId(), vehicle.id(), null, run.planningDate()).isEmpty())
                .toList();
    }

    private PlanningRun requireDraftRun(CompanyScope scope, UUID runId) {
        PlanningRun run = planningRunRepository.findByIdAndCompanyId(runId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Planning run not found."));
        if (!run.isDraft()) {
            throw new ConflictException("Only a draft planning run can be planned automatically.");
        }
        return run;
    }
}
