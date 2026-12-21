package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.FleetSimulationRequest.Kind;
import com.ebim.tms.planning.application.FleetSimulationRequest.Scenario;
import com.ebim.tms.planning.application.FleetSimulationView.CostUnavailable;
import com.ebim.tms.planning.application.FleetSimulationView.InvalidReason;
import com.ebim.tms.planning.application.FleetSimulationView.MixView;
import com.ebim.tms.planning.application.FleetSimulationView.Recommendation;
import com.ebim.tms.planning.application.FleetSimulationView.ScenarioResult;
import com.ebim.tms.planning.application.FleetSimulationView.Status;
import com.ebim.tms.planning.application.PlanningProposal.ProposedTrip;
import com.ebim.tms.planning.application.optimization.RouteOptimizationProperties;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.reference.EmissionFactorLookupPort;
import com.ebim.tms.shared.reference.EmissionFactorLookupPort.EmissionFactor;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.PlannableOrder;
import com.ebim.tms.shared.reference.VehicleCapacityReference;
import com.ebim.tms.shared.reference.VehicleLookupPort;
import com.ebim.tms.shared.security.CompanyScope;
import jakarta.annotation.PreDestroy;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The fleet simulator (ADR-040): "with how many trucks do we serve this day on time, and what does
 * each option cost?" - answered by planning the same day several times with
 * {@code OPTIMIZED_VRP_V1}, one change per scenario, and measuring every plan with one ruler.
 *
 * <h2>What it guarantees</h2>
 *
 * <ul>
 *   <li><b>Writes nothing.</b> No trip, no run change, no cache row it would not also write for a
 *       preview. A simulation is a question, not a plan; the planner applies a real plan as always.</li>
 *   <li><b>One day, one ruler.</b> Every scenario plans the same eligible, serviceable orders on the
 *       same travel matrix ({@link AutoPlanningService#simulationDay}), and is measured by
 *       {@link ProposalMeter}, priced by {@link ProposalPricer} and charged CO2 from the V73 factors
 *       exactly as a preview would be - so a difference between two rows is a difference between
 *       the scenarios.</li>
 *   <li><b>Bounded.</b> At most {@code max-scenarios}; each search's ceiling is the budget shared
 *       across them; a scenario still running past the budget is reported {@code TIMED_OUT}
 *       rather than waited for. The database is used before (the day) and after (prices) the
 *       searches, never during them, so no connection is held while trucks are being routed.</li>
 *   <li><b>Deterministic.</b> Each search is single-threaded and seeded; scenarios running side by
 *       side cannot change each other's answer.</li>
 * </ul>
 *
 * <h2>Trucks that do not exist</h2>
 *
 * <p>"What if we had twelve?" needs trucks the company does not have. They are copies of a real
 * truck - same capacity, type and carrier - flagged in the result ({@code virtualVehicles}), and
 * priced and charged CO2 <em>as that truck</em>: its rate card or own-fleet profile, its type's
 * emission factor. Nothing about them is stored.
 */
@Service
public class FleetSimulationService {

    private static final Logger log = LoggerFactory.getLogger(FleetSimulationService.class);

    /** How long past the budget a scenario is still waited for before it is reported TIMED_OUT. */
    private static final Duration GRACE = Duration.ofSeconds(15);

    private final AutoPlanningService autoPlanning;
    private final OptimizedVrpPlanningEngine engine;
    private final ProposalPricer pricer;
    private final EmissionFactorLookupPort emissionFactors;
    private final VehicleLookupPort vehicleLookupPort;
    private final FleetSimulationProperties properties;
    private final RouteOptimizationProperties optimization;
    private final TransactionTemplate readOnly;
    private final ExecutorService pool;

    public FleetSimulationService(AutoPlanningService autoPlanning, OptimizedVrpPlanningEngine engine,
            ProposalPricer pricer, EmissionFactorLookupPort emissionFactors, VehicleLookupPort vehicleLookupPort,
            FleetSimulationProperties properties, RouteOptimizationProperties optimization,
            PlatformTransactionManager transactionManager) {
        this.autoPlanning = autoPlanning;
        this.engine = engine;
        this.pricer = pricer;
        this.emissionFactors = emissionFactors;
        this.vehicleLookupPort = vehicleLookupPort;
        this.properties = properties;
        this.optimization = optimization;
        this.readOnly = new TransactionTemplate(transactionManager);
        this.readOnly.setReadOnly(true);
        AtomicInteger counter = new AtomicInteger();
        this.pool = Executors.newFixedThreadPool(properties.parallelism(), runnable -> {
            Thread thread = new Thread(runnable, "fleet-simulation-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
    }

    @PreDestroy
    void shutdown() {
        pool.shutdownNow();
    }

    public FleetSimulationView simulate(CompanyScope scope, UUID runId, FleetSimulationRequest request) {
        long started = System.nanoTime();
        List<Scenario> scenarios = withBaselineFirst(request.scenarios());
        if (scenarios.size() > properties.maxScenarios()) {
            throw new InvalidRequestException("A simulation may compare at most " + properties.maxScenarios()
                    + " scenarios, the current fleet included.");
        }
        Set<UUID> extraDepots = new LinkedHashSet<>();
        scenarios.stream().filter(scenario -> scenario.kind() == Kind.SECOND_DEPOT && scenario.depotId() != null)
                .forEach(scenario -> extraDepots.add(scenario.depotId()));

        AutoPlanningService.SimulationDay day = autoPlanning.simulationDay(scope, runId, extraDepots);
        List<VehicleCapacityReference> assignable =
                readOnly.execute(status -> vehicleLookupPort.findAssignableInCompany(scope.companyId()));

        List<Built> built = new ArrayList<>();
        for (int index = 0; index < scenarios.size(); index++) {
            built.add(build("S" + index, scenarios.get(index), day, assignable == null ? List.of() : assignable));
        }

        // The budget shared across the searches: rounds of `parallelism`, two passes each at worst
        // (strict windows, then relaxed), never below the floor nor above the size-scaled ceiling.
        int solvable = (int) built.stream().filter(b -> b.input() != null).count();
        int rounds = Math.max(1, (int) Math.ceil((double) solvable / properties.parallelism()));
        Duration share = properties.totalBudget().dividedBy(rounds * 2L);
        Duration ceiling = optimization.timeLimitFor(day.input().orders().size());
        if (share.compareTo(ceiling) < 0) {
            ceiling = share;
        }
        if (ceiling.compareTo(properties.minScenarioTimeLimit()) < 0) {
            ceiling = properties.minScenarioTimeLimit();
        }
        Duration scenarioCeiling = ceiling;

        Map<String, Future<Solved>> running = new LinkedHashMap<>();
        for (Built scenario : built) {
            if (scenario.input() != null) {
                running.put(scenario.id(), pool.submit(() -> solve(scenario, scenarioCeiling)));
            }
        }
        long deadline = System.nanoTime() + properties.totalBudget().plus(GRACE).toNanos();
        Map<String, Solved> solved = new HashMap<>();
        boolean exhausted = false;
        for (Map.Entry<String, Future<Solved>> entry : running.entrySet()) {
            try {
                long wait = Math.max(0, deadline - System.nanoTime());
                solved.put(entry.getKey(), entry.getValue().get(wait, TimeUnit.NANOSECONDS));
            } catch (TimeoutException late) {
                entry.getValue().cancel(true);
                exhausted = true;
                log.warn("fleet simulation: scenario {} of run {} still searching at the budget; reported as"
                        + " timed out.", entry.getKey(), runId);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("fleet simulation was interrupted", interrupted);
            } catch (ExecutionException failed) {
                log.warn("fleet simulation: scenario {} of run {} failed: {}", entry.getKey(), runId,
                        failed.getCause() == null ? failed.toString() : failed.getCause().toString());
            }
        }

        // Prices and footprints read rate cards, cost profiles and factors: one read-only
        // transaction after every search has finished, never one held across them.
        List<ScenarioResult> results = readOnly.execute(status -> measureAll(scope, built, solved, day, assignable));
        boolean budgetExhausted = exhausted;
        return conclude(runId, day, built.size() > 0 ? built.get(0).id() : null, results == null ? List.of() : results,
                (System.nanoTime() - started) / 1_000_000, scenarioCeiling.toSeconds(), budgetExhausted);
    }

    // --- building a scenario ---------------------------------------------------------------------

    /**
     * A scenario ready to solve: its own fleet, orders and depots, or the reason it cannot be built.
     *
     * @param templateOf virtual vehicle id -> the real vehicle it copies
     */
    private record Built(String id, Scenario spec, PlanningInput input, InvalidReason invalidReason,
            Map<UUID, VehicleCapacityReference> templateOf, String vehicleTypeCode, String depotCode,
            List<MixView> mix) {

        static Built invalid(String id, Scenario spec, InvalidReason reason) {
            return new Built(id, spec, null, reason, Map.of(), null, null, List.of());
        }
    }

    private record Solved(PlanningProposal proposal, long millis) {
    }

    private Solved solve(Built scenario, Duration ceiling) {
        long started = System.nanoTime();
        PlanningProposal proposal = engine.plan(scenario.input(), ceiling);
        return new Solved(proposal, (System.nanoTime() - started) / 1_000_000);
    }

    private static List<Scenario> withBaselineFirst(List<Scenario> asked) {
        List<Scenario> scenarios = new ArrayList<>();
        scenarios.add(Scenario.currentFleet());
        asked.stream().filter(scenario -> scenario.kind() != Kind.CURRENT_FLEET).forEach(scenarios::add);
        return scenarios;
    }

    private Built build(String id, Scenario spec, AutoPlanningService.SimulationDay day,
            List<VehicleCapacityReference> assignable) {
        PlanningInput base = day.input();
        List<VehicleCapacityReference> free = base.vehicles();
        return switch (spec.kind()) {
            case CURRENT_FLEET -> free.isEmpty() ? Built.invalid(id, spec, InvalidReason.NO_FREE_FLEET)
                    : new Built(id, spec, base, null, Map.of(), null, null, List.of());
            case FLEET_SIZE -> fleetSize(id, spec, base, assignable);
            case VEHICLE_MIX -> vehicleMix(id, spec, base, assignable);
            case WIDER_WINDOWS -> widerWindows(id, spec, base);
            case SECOND_DEPOT -> secondDepot(id, spec, base, day.places());
        };
    }

    private Built fleetSize(String id, Scenario spec, PlanningInput base, List<VehicleCapacityReference> assignable) {
        if (spec.vehicles() == null) {
            return Built.invalid(id, spec, InvalidReason.VEHICLES_REQUIRED);
        }
        if (spec.vehicles() > properties.maxFleetSize()) {
            return Built.invalid(id, spec, InvalidReason.FLEET_TOO_LARGE);
        }
        List<VehicleCapacityReference> pool = spec.vehicleTypeId() == null ? base.vehicles()
                : base.vehicles().stream().filter(v -> spec.vehicleTypeId().equals(v.vehicleTypeId())).toList();
        VehicleCapacityReference template = spec.vehicleTypeId() == null
                ? mostCommon(base.vehicles().isEmpty() ? assignable : base.vehicles())
                : pool.stream().findFirst().orElseGet(() -> assignable.stream()
                        .filter(v -> spec.vehicleTypeId().equals(v.vehicleTypeId())).findFirst().orElse(null));
        if (template == null) {
            return Built.invalid(id, spec,
                    spec.vehicleTypeId() == null ? InvalidReason.NO_FLEET : InvalidReason.UNKNOWN_VEHICLE_TYPE);
        }
        Map<UUID, VehicleCapacityReference> templateOf = new LinkedHashMap<>();
        List<VehicleCapacityReference> fleet = new ArrayList<>(pool.stream().limit(spec.vehicles()).toList());
        addCopies(id, fleet, template, spec.vehicles() - fleet.size(), templateOf);
        return new Built(id, spec, base.withScenario(base.orders(), heaviestFirst(fleet), Map.of()), null,
                templateOf, spec.vehicleTypeId() == null ? null : template.vehicleTypeCode(), null, List.of());
    }

    private Built vehicleMix(String id, Scenario spec, PlanningInput base, List<VehicleCapacityReference> assignable) {
        if (spec.mix().isEmpty()) {
            return Built.invalid(id, spec, InvalidReason.MIX_REQUIRED);
        }
        Map<UUID, VehicleCapacityReference> templateOf = new LinkedHashMap<>();
        List<VehicleCapacityReference> fleet = new ArrayList<>();
        List<MixView> mix = new ArrayList<>();
        for (FleetSimulationRequest.MixEntry entry : spec.mix()) {
            List<VehicleCapacityReference> ofType = base.vehicles().stream()
                    .filter(v -> entry.vehicleTypeId().equals(v.vehicleTypeId())).toList();
            VehicleCapacityReference template = ofType.stream().findFirst().orElseGet(() -> assignable.stream()
                    .filter(v -> entry.vehicleTypeId().equals(v.vehicleTypeId())).findFirst().orElse(null));
            if (template == null) {
                return Built.invalid(id, spec, InvalidReason.UNKNOWN_VEHICLE_TYPE);
            }
            mix.add(new MixView(entry.vehicleTypeId(), template.vehicleTypeCode(), entry.count()));
            List<VehicleCapacityReference> taken = ofType.stream().limit(entry.count()).toList();
            fleet.addAll(taken);
            addCopies(id, fleet, template, entry.count() - taken.size(), templateOf);
        }
        if (fleet.isEmpty()) {
            return Built.invalid(id, spec, InvalidReason.EMPTY_FLEET);
        }
        if (fleet.size() > properties.maxFleetSize()) {
            return Built.invalid(id, spec, InvalidReason.FLEET_TOO_LARGE);
        }
        return new Built(id, spec, base.withScenario(base.orders(), heaviestFirst(fleet), Map.of()), null,
                templateOf, null, null, mix);
    }

    private Built widerWindows(String id, Scenario spec, PlanningInput base) {
        if (spec.windowMinutes() == null) {
            return Built.invalid(id, spec, InvalidReason.WINDOW_MINUTES_REQUIRED);
        }
        if (base.vehicles().isEmpty()) {
            return Built.invalid(id, spec, InvalidReason.NO_FREE_FLEET);
        }
        int minutes = spec.windowMinutes();
        List<PlannableOrder> widened = base.orders().stream().map(order -> widen(order, minutes)).toList();
        return new Built(id, spec, base.withScenario(widened, base.vehicles(), Map.of()), null, Map.of(), null, null,
                List.of());
    }

    private Built secondDepot(String id, Scenario spec, PlanningInput base, Map<UUID, MasterReference> places) {
        if (spec.depotId() == null) {
            return Built.invalid(id, spec, InvalidReason.DEPOT_REQUIRED);
        }
        if (spec.depotId().equals(base.originId())) {
            return Built.invalid(id, spec, InvalidReason.DEPOT_IS_THE_RUN_ORIGIN);
        }
        MasterReference depot = places.get(spec.depotId());
        if (depot == null) {
            return Built.invalid(id, spec, InvalidReason.DEPOT_NOT_FOUND);
        }
        if (!depot.hasCoordinates()) {
            return Built.invalid(id, spec, InvalidReason.DEPOT_WITHOUT_COORDINATES);
        }
        List<VehicleCapacityReference> free = base.vehicles();
        if (free.size() < 2) {
            return Built.invalid(id, spec, InvalidReason.FLEET_TOO_SMALL_TO_SPLIT);
        }
        int atDepot = Math.min(free.size() - 1,
                spec.vehiclesAtDepot() == null ? free.size() / 2 : spec.vehiclesAtDepot());
        // Every other truck first, so both depots get a mix of sizes; then from the end.
        Map<UUID, UUID> origins = new LinkedHashMap<>();
        for (int index = 1; index < free.size() && origins.size() < atDepot; index += 2) {
            origins.put(free.get(index).id(), spec.depotId());
        }
        for (int index = free.size() - 1; index >= 0 && origins.size() < atDepot; index--) {
            origins.putIfAbsent(free.get(index).id(), spec.depotId());
        }
        return new Built(id, spec, base.withScenario(base.orders(), free, origins), null, Map.of(), null,
                depot.code(), List.of());
    }

    private static void addCopies(String scenarioId, List<VehicleCapacityReference> fleet,
            VehicleCapacityReference template, int copies, Map<UUID, VehicleCapacityReference> templateOf) {
        for (int copy = 1; copy <= copies; copy++) {
            UUID virtualId = UUID.nameUUIDFromBytes(("fleet-simulation:" + scenarioId + ":" + template.id() + ":" + copy)
                    .getBytes(StandardCharsets.UTF_8));
            fleet.add(new VehicleCapacityReference(virtualId, "SIM-" + template.code() + "-" + copy, null,
                    template.carrierId(), template.carrierName(), template.vehicleTypeId(), template.vehicleTypeCode(),
                    template.maxWeightKg(), template.maxVolumeM3(), template.maxPallets(), true, "AVAILABLE",
                    template.lengthM(), template.widthM(), template.heightM(), template.floorFillFactor()));
            templateOf.put(virtualId, template);
        }
    }

    /** The most frequent vehicle type's first truck - ties go to the heavier, which the list puts first. */
    private static VehicleCapacityReference mostCommon(List<VehicleCapacityReference> vehicles) {
        Map<UUID, Integer> count = new LinkedHashMap<>();
        vehicles.forEach(v -> count.merge(v.vehicleTypeId(), 1, Integer::sum));
        VehicleCapacityReference best = null;
        int bestCount = 0;
        for (VehicleCapacityReference vehicle : vehicles) {
            int n = count.getOrDefault(vehicle.vehicleTypeId(), 0);
            if (n > bestCount) {
                best = vehicle;
                bestCount = n;
            }
        }
        return best;
    }

    private static List<VehicleCapacityReference> heaviestFirst(List<VehicleCapacityReference> fleet) {
        return fleet.stream().sorted(Comparator.comparing(VehicleCapacityReference::maxWeightKg,
                Comparator.nullsLast(Comparator.reverseOrder())).thenComparing(VehicleCapacityReference::code,
                Comparator.nullsLast(Comparator.naturalOrder()))).toList();
    }

    /** The order with its requested window opened by {@code minutes} each side, never past midnight. */
    static PlannableOrder widen(PlannableOrder order, int minutes) {
        if (order.requestedWindowStart() == null && order.requestedWindowEnd() == null) {
            return order;
        }
        LocalTime start = order.requestedWindowStart();
        if (start != null) {
            start = start.toSecondOfDay() <= minutes * 60L ? LocalTime.MIDNIGHT : start.minusMinutes(minutes);
        }
        LocalTime end = order.requestedWindowEnd();
        if (end != null) {
            LocalTime lastMinute = LocalTime.of(23, 59);
            end = end.toSecondOfDay() + minutes * 60L >= lastMinute.toSecondOfDay() ? lastMinute
                    : end.plusMinutes(minutes);
        }
        return new PlannableOrder(order.id(), order.orderNumber(), order.originId(), order.destinationId(),
                order.customerName(), order.customerReference(), order.serviceDate(), order.priority(), start, end,
                order.totalWeightKg(), order.totalVolumeM3(), order.totalPallets(), order.externalSource(),
                order.externalReference(), order.allocated(), order.planningVolumeM3(), order.floorAreaM2(),
                order.maxStackHeightM(), order.maxUnitHeightM());
    }

    // --- measuring ---------------------------------------------------------------------------------

    private List<ScenarioResult> measureAll(CompanyScope scope, List<Built> built, Map<String, Solved> solved,
            AutoPlanningService.SimulationDay day, List<VehicleCapacityReference> assignable) {
        Set<UUID> types = new HashSet<>();
        built.stream().filter(b -> b.input() != null).forEach(b -> b.input().vehicles()
                .forEach(v -> types.add(v.vehicleTypeId())));
        types.remove(null);
        Map<UUID, EmissionFactor> factors = types.isEmpty() ? Map.of()
                : emissionFactors.factorsOf(types, scope.companyId());

        List<ScenarioResult> results = new ArrayList<>();
        for (Built scenario : built) {
            Solved answer = solved.get(scenario.id());
            if (scenario.input() == null) {
                results.add(empty(scenario, Status.INVALID, scenario.invalidReason()));
            } else if (answer == null) {
                results.add(empty(scenario, running(scenario, solved) ? Status.TIMED_OUT : Status.INVALID,
                        running(scenario, solved) ? null : InvalidReason.SOLVER_FAILED));
            } else {
                results.add(measure(scope, scenario, answer, factors, assignable));
            }
        }
        return results;
    }

    private static boolean running(Built scenario, Map<String, Solved> solved) {
        return !solved.containsKey(scenario.id());
    }

    private ScenarioResult measure(CompanyScope scope, Built scenario, Solved answer, Map<UUID, EmissionFactor> factors,
            List<VehicleCapacityReference> assignable) {
        PlanningInput input = scenario.input();
        List<ProposedTrip> trips = answer.proposal().trips();
        PlanningKpis kpis = ProposalMeter.measure(input, trips, answer.proposal().unplanned().size());

        ProposalPricing pricing = price(scope, input, trips, scenario.templateOf(), assignable);

        BigDecimal co2 = BigDecimal.ZERO;
        int covered = 0;
        Map<UUID, VehicleCapacityReference> vehicles = new HashMap<>();
        input.vehicles().forEach(v -> vehicles.put(v.id(), v));
        for (ProposedTrip trip : trips) {
            VehicleCapacityReference vehicle = vehicles.get(trip.vehicleId());
            EmissionFactor factor = vehicle == null || vehicle.vehicleTypeId() == null ? null
                    : factors.get(vehicle.vehicleTypeId());
            BigDecimal km = ProposalMeter.drive(input, input.originOf(trip.vehicleId()), trip.stopLocationIds()).km();
            if (factor != null && factor.kgCo2ePerKm() != null && factor.kgCo2ePerKm().signum() > 0) {
                co2 = co2.add(km.multiply(factor.kgCo2ePerKm()));
                covered++;
            }
        }
        // No factor, no figure: a footprint that silently left out a truck is the most flattering
        // number a sustainability column can print (EmissionCalculator, V73).
        BigDecimal co2Kg = !trips.isEmpty() && covered == trips.size() ? co2.setScale(1, RoundingMode.HALF_UP) : null;

        Scenario spec = scenario.spec();
        return new ScenarioResult(scenario.id(), FleetSimulationView.Kind.of(spec.kind()), Status.SOLVED, null,
                spec.vehicles(), spec.vehicleTypeId(), scenario.vehicleTypeCode(), scenario.mix(),
                spec.windowMinutes(), spec.depotId(), scenario.depotCode(), atDepot(input), input.vehicles().size(),
                scenario.templateOf().size(), kpis.vehicles(), kpis.trips(), kpis.plannedOrders(),
                kpis.unplannedOrders(), kpis.lateOrders(), kpis.totalDistanceKm(), kpis.totalDurationMinutes(),
                kpis.weightUtilizationPercent(), kpis.volumeUtilizationPercent(), pricing.totalCost(),
                pricing.currency(), unavailable(pricing), pricing.mixesPriceAndCost(), pricing.incompleteTrips(), co2Kg,
                covered, null, null, 0, false, answer.millis());
    }

    private static Integer atDepot(PlanningInput input) {
        return input.vehicleOrigins().isEmpty() ? null : input.vehicleOrigins().size();
    }

    private static CostUnavailable unavailable(ProposalPricing pricing) {
        if (pricing.totalCost() != null) {
            return null;
        }
        return pricing.reason() == null ? CostUnavailable.NO_TRIPS : CostUnavailable.valueOf(pricing.reason().name());
    }

    /**
     * The scenario's cost with the auto-plan preview's own rules ({@link ProposalPricer}): copies are
     * priced as the truck they copy, and each depot's trips are priced from that depot. Never a
     * partial total - one trip without a price leaves the whole scenario without one.
     */
    private ProposalPricing price(CompanyScope scope, PlanningInput input, List<ProposedTrip> trips,
            Map<UUID, VehicleCapacityReference> templateOf, List<VehicleCapacityReference> assignable) {
        if (trips.isEmpty()) {
            return ProposalPricing.none(ProposalPricing.UnpricedReason.NO_TRIPS, 0, 0);
        }
        Map<UUID, VehicleCapacityReference> real = new LinkedHashMap<>();
        input.vehicles().stream().filter(v -> !templateOf.containsKey(v.id())).forEach(v -> real.put(v.id(), v));
        templateOf.values().forEach(template -> real.putIfAbsent(template.id(), template));

        Map<UUID, List<ProposedTrip>> byDepot = new LinkedHashMap<>();
        for (ProposedTrip trip : trips) {
            VehicleCapacityReference template = templateOf.get(trip.vehicleId());
            ProposedTrip priced = template == null ? trip : new ProposedTrip(template.id(), trip.routeId(),
                    trip.orderIds(), trip.stopLocationIds(), trip.bindingDimension());
            byDepot.computeIfAbsent(input.originOf(trip.vehicleId()), ignored -> new ArrayList<>()).add(priced);
        }

        BigDecimal total = BigDecimal.ZERO;
        String currency = null;
        int priced = 0;
        int ownFleet = 0;
        int incomplete = 0;
        for (Map.Entry<UUID, List<ProposedTrip>> depot : byDepot.entrySet()) {
            PlanningInput pricing = new PlanningInput(depot.getKey(), input.planningDate(), input.orders(),
                    List.copyOf(real.values()), input.routes(), input.travel(), input.serviceMinutesByLocation(),
                    input.shift(), input.geometry(), Map.of());
            ProposalPricing part = pricer.price(scope.companyId(), pricing, depot.getValue());
            if (part.totalCost() == null) {
                return ProposalPricing.none(part.reason() == null ? ProposalPricing.UnpricedReason.NO_TRIPS
                        : part.reason(), priced + part.pricedTrips(), trips.size());
            }
            if (currency != null && !currency.equals(part.currency())) {
                return ProposalPricing.none(ProposalPricing.UnpricedReason.MIXED_CURRENCIES, priced, trips.size());
            }
            currency = part.currency();
            total = total.add(part.totalCost());
            priced += part.pricedTrips();
            ownFleet += part.ownFleetCostedTrips();
            incomplete += part.incompleteTrips();
        }
        return ProposalPricing.of(total, currency, trips.size(), ownFleet, incomplete);
    }

    private static ScenarioResult empty(Built scenario, Status status, InvalidReason reason) {
        Scenario spec = scenario.spec();
        return new ScenarioResult(scenario.id(), FleetSimulationView.Kind.of(spec.kind()), status, reason,
                spec.vehicles(), spec.vehicleTypeId(), scenario.vehicleTypeCode(), scenario.mix(), spec.windowMinutes(),
                spec.depotId(), scenario.depotCode(), scenario.input() == null ? spec.vehiclesAtDepot()
                        : atDepot(scenario.input()),
                scenario.input() == null ? 0 : scenario.input().vehicles().size(), scenario.templateOf().size(), 0, 0,
                0, 0, 0, null, 0, null, null, null, null, CostUnavailable.NOT_SOLVED, false, 0, null, 0, null, null, 0,
                false, 0);
    }

    // --- the recommendation ------------------------------------------------------------------------

    private static FleetSimulationView conclude(UUID runId, AutoPlanningService.SimulationDay day, String baselineId,
            List<ScenarioResult> results, long elapsedMillis, long ceilingSeconds, boolean exhausted) {
        ScenarioResult baseline = results.stream().filter(r -> r.id().equals(baselineId)).findFirst().orElse(null);

        List<ScenarioResult> solved = results.stream().filter(r -> r.status() == Status.SOLVED).toList();
        List<ScenarioResult> onTime = solved.stream().filter(ScenarioResult::allOnTime).toList();
        Comparator<ScenarioResult> cheaper = Comparator.comparing(ScenarioResult::estimatedCost,
                Comparator.nullsLast(Comparator.naturalOrder()));
        Comparator<ScenarioResult> shorter = Comparator.comparing(ScenarioResult::totalDistanceKm,
                Comparator.nullsLast(Comparator.naturalOrder()));
        ScenarioResult best;
        Recommendation why;
        if (!onTime.isEmpty()) {
            best = onTime.stream().min(Comparator.comparingInt(ScenarioResult::vehiclesUsed)
                    .thenComparingInt(ScenarioResult::fleetSize).thenComparing(cheaper).thenComparing(shorter)
                    .thenComparing(ScenarioResult::id)).orElseThrow();
            why = Recommendation.ALL_ON_TIME_FEWEST_VEHICLES;
        } else if (!solved.isEmpty()) {
            best = solved.stream().min(Comparator.comparingInt((ScenarioResult r) -> r.lateOrders() + r.unplannedOrders())
                    .thenComparingInt(ScenarioResult::unplannedOrders).thenComparingInt(ScenarioResult::vehiclesUsed)
                    .thenComparing(cheaper).thenComparing(shorter).thenComparing(ScenarioResult::id)).orElseThrow();
            why = Recommendation.FEWEST_LATE_OR_UNPLANNED;
        } else {
            best = null;
            why = Recommendation.NONE;
        }

        List<ScenarioResult> finished = new ArrayList<>();
        for (ScenarioResult r : results) {
            BigDecimal costDelta = null;
            BigDecimal kmDelta = null;
            int vehiclesDelta = 0;
            if (baseline != null && baseline.status() == Status.SOLVED && r.status() == Status.SOLVED) {
                if (r.estimatedCost() != null && baseline.estimatedCost() != null
                        && Objects.equals(r.currency(), baseline.currency())) {
                    costDelta = r.estimatedCost().subtract(baseline.estimatedCost());
                }
                kmDelta = r.totalDistanceKm().subtract(baseline.totalDistanceKm());
                vehiclesDelta = r.vehiclesUsed() - baseline.vehiclesUsed();
            }
            finished.add(new ScenarioResult(r.id(), r.kind(), r.status(), r.invalidReason(), r.requestedVehicles(),
                    r.vehicleTypeId(), r.vehicleTypeCode(), r.mix(), r.windowMinutes(), r.depotId(), r.depotCode(),
                    r.vehiclesAtDepot(), r.fleetSize(), r.virtualVehicles(), r.vehiclesUsed(), r.trips(),
                    r.plannedOrders(), r.unplannedOrders(), r.lateOrders(), r.totalDistanceKm(),
                    r.totalDurationMinutes(), r.weightUtilizationPercent(), r.volumeUtilizationPercent(),
                    r.estimatedCost(), r.currency(), r.costUnavailable(), r.mixesPriceAndCost(),
                    r.costIncompleteTrips(), r.co2Kg(), r.co2CoveredTrips(), costDelta, kmDelta, vehiclesDelta,
                    best != null && best.id().equals(r.id()),
                    r.solveMillis()));
        }
        PlanningInput input = day.input();
        return new FleetSimulationView(runId, input.planningDate(), input.orders().size(), day.excludedByCalendar(),
                input.vehicles().size(), input.travel().anyEstimated(), baselineId, best == null ? null : best.id(), why,
                elapsedMillis, ceilingSeconds, exhausted, finished);
    }
}
