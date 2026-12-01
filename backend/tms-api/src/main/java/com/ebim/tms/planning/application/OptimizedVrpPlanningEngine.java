package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.PlanningProposal.ProposedTrip;
import com.ebim.tms.planning.application.PlanningProposal.UnplannedOrder;
import com.ebim.tms.planning.application.PlanningProposal.UnplannedReason;
import com.ebim.tms.planning.application.optimization.RouteOptimizationProperties;
import com.ebim.tms.planning.application.optimization.RouteSequenceOptimizer;
import com.ebim.tms.planning.application.optimization.VrpProblem;
import com.ebim.tms.planning.application.optimization.VrpSolution;
import com.ebim.tms.shared.reference.OrderAmounts;
import com.ebim.tms.shared.reference.PlannableOrder;
import com.ebim.tms.shared.reference.VehicleCapacityReference;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Multi-vehicle route optimisation as a planning engine: {@code OPTIMIZED_VRP_V1} (ADR-034).
 *
 * <p>{@code HEURISTIC_V1} and {@code PLANNING_V2} decide <em>which</em> orders travel together by
 * corridor and loading order, and only then - V2 - sequence the stops nearest-neighbour. This
 * engine decides assignment and sequence together, as one capacitated vehicle routing problem
 * with time windows, solved by the {@link RouteSequenceOptimizer} port (jsprit today):
 *
 * <ul>
 *   <li><b>capacity</b> - weight, volume, pallets and floor area, each order re-stacked for the
 *       vehicle's height through {@link PlanningInput#loadOn} (ADR-022). The solver is given the
 *       most demanding re-stacking across the fleet, and every route is re-checked afterwards
 *       against its own vehicle with the exact {@link CapacityLimits#accommodates} rule the manual
 *       board uses, so nothing the solver proposes can be refused at apply time for capacity;</li>
 *   <li><b>unit height</b> - an order taller than a vehicle is kept off it with solver skills;</li>
 *   <li><b>time windows</b> - the order's requested window, hard on the first pass and relaxed
 *       (planned late, counted late) for an order no vehicle can reach in time;</li>
 *   <li><b>the shift</b> - departure and maximum duration ({@link PlanningShift}), hard;</li>
 *   <li><b>distances</b> - the {@link TravelMatrix} {@code AutoPlanningService} resolved from
 *       {@code RoutingPort}, so the plan improves by itself when a road provider is configured.</li>
 * </ul>
 *
 * <p>Like every engine it is a pure function of its input, deterministic for a fixed seed and
 * iteration bound, and it only proposes: {@code AutoPlanningService} writes the trips through
 * {@code TripService} like any other proposal, as drafts. Orders come out on each trip in visiting
 * order, so the stops the trip derives from them ({@code Trip.syncStops} appends in assignment
 * order) are the optimised sequence without a second write.
 */
@Component
public class OptimizedVrpPlanningEngine implements PlanningEngine {

    public static final String NAME = "OPTIMIZED_VRP_V1";

    /** Integer scales of the four capacity dimensions the solver sees. */
    private static final int WEIGHT_SCALE = 10;      // 0.1 kg
    private static final int VOLUME_SCALE = 1000;    // litres
    private static final int PALLET_SCALE = 100;     // hundredths of a pallet
    private static final int FLOOR_SCALE = 100;      // dm2

    private static final String ANY_HEIGHT = "H_ANY";

    private final RouteSequenceOptimizer optimizer;
    private final RouteOptimizationProperties properties;

    public OptimizedVrpPlanningEngine(RouteSequenceOptimizer optimizer, RouteOptimizationProperties properties) {
        this.optimizer = optimizer;
        this.properties = properties;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public PlanningProposal plan(PlanningInput input) {
        return plan(input, null);
    }

    /**
     * The same plan with the search's wall-clock ceiling set by the caller - the fleet simulator
     * (ADR-040), which shares one bounded budget across its scenarios. Null keeps the configured,
     * size-scaled ceiling ({@link RouteOptimizationProperties#settingsFor}).
     */
    public PlanningProposal plan(PlanningInput input, java.time.Duration ceiling) {
        if (input.orders().isEmpty()) {
            return PlanningProposal.empty(NAME);
        }

        List<UnplannedOrder> unplanned = new ArrayList<>();
        List<PlannableOrder> outstanding = new ArrayList<>();
        // Sorted, so the solver sees the same job order whatever order the query returned rows in.
        List<PlannableOrder> sorted = input.orders().stream()
                .sorted(Comparator.comparing(PlannableOrder::orderNumber, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(PlannableOrder::id))
                .toList();
        for (PlannableOrder order : sorted) {
            if (order.pending().isZero() && !OrderAmounts.wholeOf(order).isZero()) {
                unplanned.add(new UnplannedOrder(order.id(), order.orderNumber(), UnplannedReason.FULLY_ALLOCATED));
            } else if (input.vehicles().isEmpty()) {
                unplanned.add(new UnplannedOrder(order.id(), order.orderNumber(), UnplannedReason.NO_FLEET));
            } else if (tallerThanEveryVehicle(order, input.vehicles())) {
                unplanned.add(new UnplannedOrder(order.id(), order.orderNumber(),
                        UnplannedReason.ITEM_TALLER_THAN_VEHICLE));
            } else if (input.vehicles().stream().noneMatch(vehicle -> takes(vehicle, order, input))) {
                unplanned.add(new UnplannedOrder(order.id(), order.orderNumber(),
                        UnplannedReason.EXCEEDS_LARGEST_VEHICLE));
            } else {
                outstanding.add(order);
            }
        }
        if (outstanding.isEmpty()) {
            return new PlanningProposal(NAME, List.of(), unplanned,
                    ProposalMeter.measure(input, List.of(), unplanned.size()));
        }

        Translation translation = translate(input, outstanding, ceiling);
        VrpSolution solution = optimizer.solve(translation.problem());

        Map<String, List<PlannableOrder>> orderByJob = translation.orderByJob();
        Map<String, VehicleCapacityReference> vehicleById = new HashMap<>();
        input.vehicles().forEach(vehicle -> vehicleById.put(vehicle.id().toString(), vehicle));
        Corridors corridors = Corridors.of(input.routes());

        List<ProposedTrip> trips = new ArrayList<>();
        Set<UUID> placed = new HashSet<>();
        for (VrpSolution.Route route : solution.routes()) {
            VehicleCapacityReference vehicle = vehicleById.get(route.vehicleId());
            if (vehicle == null) {
                continue;
            }
            CapacityLimits limits = CapacityLimits.of(vehicle);
            CapacityLoad load = CapacityLoad.EMPTY;
            List<UUID> orderIds = new ArrayList<>();
            LinkedHashSet<UUID> stops = new LinkedHashSet<>();
            List<PlannableOrder> routed = new ArrayList<>();
            for (String jobId : route.jobIds()) {
                routed.addAll(orderByJob.getOrDefault(jobId, List.of()));
            }
            for (PlannableOrder order : routed) {
                CapacityLoad candidate = load.plus(input.loadOn(order, order.pending(), limits));
                // The exact rule, per vehicle: the solver saw a conservative envelope, so this only
                // ever refuses if that envelope and the rule disagree - and then honestly.
                if (!limits.admitsUnitHeight(order.maxUnitHeightM()) || !limits.accommodates(candidate)) {
                    continue;
                }
                load = candidate;
                orderIds.add(order.id());
                stops.add(order.destinationId());
                placed.add(order.id());
            }
            if (orderIds.isEmpty()) {
                continue;
            }
            trips.add(new ProposedTrip(vehicle.id(), corridorOf(stops, corridors), orderIds, List.copyOf(stops),
                    limits.bindingDimension(load)));
        }

        for (PlannableOrder order : outstanding) {
            if (!placed.contains(order.id())) {
                unplanned.add(new UnplannedOrder(order.id(), order.orderNumber(), reasonFor(order, input)));
            }
        }
        return new PlanningProposal(NAME, trips, unplanned, ProposalMeter.measure(input, trips, unplanned.size()));
    }

    // --- translation into the solver's vocabulary -----------------------------------------

    private record Translation(VrpProblem problem, Map<String, List<PlannableOrder>> orderByJob) {
    }

    private Translation translate(PlanningInput input, List<PlannableOrder> orders, java.time.Duration ceiling) {
        // Locations: the origin first, then any other depot a vehicle leaves from (multi-depot,
        // ADR-034 scale addendum), then each destination once, in first-seen order.
        List<UUID> locations = new ArrayList<>();
        locations.add(input.originId());
        Map<UUID, Integer> indexOf = new HashMap<>();
        indexOf.put(input.originId(), 0);
        for (VehicleCapacityReference vehicle : input.vehicles()) {
            UUID depot = input.originOf(vehicle.id());
            if (!indexOf.containsKey(depot)) {
                indexOf.put(depot, locations.size());
                locations.add(depot);
            }
        }
        Map<UUID, Integer> ordersAt = new HashMap<>();
        for (PlannableOrder order : orders) {
            if (!indexOf.containsKey(order.destinationId())) {
                indexOf.put(order.destinationId(), locations.size());
                locations.add(order.destinationId());
            }
            ordersAt.merge(order.destinationId(), 1, Integer::sum);
        }
        int size = locations.size();
        double[][] km = new double[size][size];
        double[][] minutes = new double[size][size];
        for (int from = 0; from < size; from++) {
            for (int to = 0; to < size; to++) {
                if (from != to) {
                    km[from][to] = input.travel().distanceKm(locations.get(from), locations.get(to)).doubleValue();
                    minutes[from][to] = input.travel().travelMinutes(locations.get(from), locations.get(to));
                }
            }
        }

        HeightClasses heights = HeightClasses.of(input.vehicles());
        double departure = minuteOfDay(input.shift().departureAt());
        double shiftEnd = departure + input.shift().maxMinutes();

        List<VrpProblem.Vehicle> vehicles = new ArrayList<>();
        for (VehicleCapacityReference vehicle : input.vehicles()) {
            CapacityLimits limits = CapacityLimits.of(vehicle);
            vehicles.add(new VrpProblem.Vehicle(vehicle.id().toString(), new int[] {
                capacity(limits.maxWeightKg(), WEIGHT_SCALE),
                capacity(limits.maxVolumeM3(), VOLUME_SCALE),
                capacity(limits.maxPallets(), PALLET_SCALE),
                capacity(limits.maxFloorAreaM2(), FLOOR_SCALE),
            }, departure, shiftEnd, heights.skillsOf(vehicle), indexOf.get(input.originOf(vehicle.id()))));
        }

        // Distinct limits, so an order is re-stacked once per vehicle shape rather than per vehicle.
        Set<CapacityLimits> shapes = new LinkedHashSet<>();
        input.vehicles().forEach(vehicle -> shapes.add(CapacityLimits.of(vehicle)));

        List<VrpProblem.Job> single = new ArrayList<>();
        Map<String, PlannableOrder> orderOfJob = new LinkedHashMap<>();
        for (PlannableOrder order : orders) {
            int[] demand = new int[4];
            for (CapacityLimits shape : shapes) {
                CapacityLoad load = input.loadOn(order, order.pending(), shape);
                demand[0] = Math.max(demand[0], demand(load.weightKg(), WEIGHT_SCALE));
                demand[1] = Math.max(demand[1], demand(load.volumeM3(), VOLUME_SCALE));
                demand[2] = Math.max(demand[2], demand(load.pallets(), PALLET_SCALE));
                demand[3] = Math.max(demand[3], demand(load.floorAreaM2(), FLOOR_SCALE));
            }
            String jobId = order.id().toString();
            double service = (double) input.serviceMinutesAt(order.destinationId())
                    / ordersAt.getOrDefault(order.destinationId(), 1);
            single.add(new VrpProblem.Job(jobId, indexOf.get(order.destinationId()), demand, service,
                    order.requestedWindowStart() == null ? null : minuteOfDay(order.requestedWindowStart()),
                    order.requestedWindowEnd() == null ? null : minuteOfDay(order.requestedWindowEnd()),
                    heights.requiredFor(order.maxUnitHeightM())));
            orderOfJob.put(jobId, order);
        }

        List<VrpProblem.Job> jobs = new ArrayList<>();
        Map<String, List<PlannableOrder>> orderByJob = new LinkedHashMap<>();
        for (List<VrpProblem.Job> site : SiteGrouping.sites(single, locations, input.travel())) {
            VrpProblem.Job merged = site.size() > 1 ? SiteGrouping.merge(site, vehicles) : null;
            if (merged != null) {
                jobs.add(merged);
                orderByJob.put(merged.id(), site.stream().map(job -> orderOfJob.get(job.id())).toList());
            } else {
                for (VrpProblem.Job job : site) {
                    jobs.add(job);
                    orderByJob.put(job.id(), List.of(orderOfJob.get(job.id())));
                }
            }
        }

        VrpProblem.Settings settings = ceiling == null
                ? properties.settingsFor(jobs.size()) : properties.settings().withTimeLimit(ceiling);
        return new Translation(new VrpProblem(0, km, minutes, vehicles, jobs, settings), orderByJob);
    }

    /**
     * Vehicle heights as nested skills: a vehicle of height h holds a skill for every height class
     * at or below h, and an order needs the smallest class that admits its tallest unit. A vehicle
     * that declares no height admits everything and holds every class.
     */
    private record HeightClasses(List<BigDecimal> ascending) {

        static HeightClasses of(List<VehicleCapacityReference> vehicles) {
            TreeSet<BigDecimal> heights = new TreeSet<>();
            vehicles.forEach(vehicle -> {
                if (vehicle.heightM() != null) {
                    heights.add(vehicle.heightM().stripTrailingZeros());
                }
            });
            return new HeightClasses(List.copyOf(heights));
        }

        Set<String> skillsOf(VehicleCapacityReference vehicle) {
            Set<String> skills = new HashSet<>();
            for (int index = 0; index < ascending.size(); index++) {
                if (vehicle.heightM() == null || ascending.get(index).compareTo(vehicle.heightM()) <= 0) {
                    skills.add("H" + index);
                }
            }
            if (vehicle.heightM() == null) {
                skills.add(ANY_HEIGHT);
            }
            return skills;
        }

        Set<String> requiredFor(BigDecimal unitHeight) {
            if (unitHeight == null || ascending.isEmpty()) {
                return Set.of();
            }
            for (int index = 0; index < ascending.size(); index++) {
                if (unitHeight.compareTo(ascending.get(index)) <= 0) {
                    return Set.of("H" + index);
                }
            }
            return Set.of(ANY_HEIGHT);
        }
    }

    // --- helpers ---------------------------------------------------------------------------

    /**
     * Why an order the solver could not place stayed out. A single stop that cannot be driven and
     * served inside the shift is {@code EXCEEDS_SHIFT}; anything else is a fleet that ran out.
     */
    private static UnplannedReason reasonFor(PlannableOrder order, PlanningInput input) {
        long alone = Long.MAX_VALUE;
        Set<UUID> depots = new LinkedHashSet<>();
        depots.add(input.originId());
        input.vehicles().forEach(vehicle -> depots.add(input.originOf(vehicle.id())));
        for (UUID depot : depots) {
            alone = Math.min(alone, ProposalMeter.drive(input, depot, List.of(order.destinationId())).minutes());
        }
        return input.shift().accommodates(alone) ? UnplannedReason.NO_VEHICLE_AVAILABLE : UnplannedReason.EXCEEDS_SHIFT;
    }

    /** The corridor every stop belongs to, or null when the stops span several (or none). */
    private static UUID corridorOf(Set<UUID> stops, Corridors corridors) {
        UUID common = null;
        for (UUID stop : stops) {
            UUID route = corridors.routeFor(stop);
            if (route == null || (common != null && !common.equals(route))) {
                return null;
            }
            common = route;
        }
        return common;
    }

    private static boolean tallerThanEveryVehicle(PlannableOrder order, List<VehicleCapacityReference> vehicles) {
        return order.maxUnitHeightM() != null && !vehicles.isEmpty() && vehicles.stream()
                .noneMatch(vehicle -> CapacityLimits.of(vehicle).admitsUnitHeight(order.maxUnitHeightM()));
    }

    private static boolean takes(VehicleCapacityReference vehicle, PlannableOrder order, PlanningInput input) {
        CapacityLimits limits = CapacityLimits.of(vehicle);
        return limits.admitsUnitHeight(order.maxUnitHeightM())
                && limits.accommodates(input.loadOn(order, order.pending(), limits));
    }

    private static double minuteOfDay(LocalTime time) {
        return time.toSecondOfDay() / 60.0;
    }

    /** A limit rounded down, so the solver never believes in capacity the vehicle does not have. */
    private static int capacity(BigDecimal limit, int scale) {
        if (limit == null) {
            return Integer.MAX_VALUE / 2;
        }
        return limit.multiply(BigDecimal.valueOf(scale)).setScale(0, RoundingMode.FLOOR)
                .min(BigDecimal.valueOf(Integer.MAX_VALUE / 2)).intValue();
    }

    /** A demand rounded up, for the same reason. */
    private static int demand(BigDecimal amount, int scale) {
        if (amount == null || amount.signum() <= 0) {
            return 0;
        }
        return amount.multiply(BigDecimal.valueOf(scale)).setScale(0, RoundingMode.CEILING)
                .min(BigDecimal.valueOf(Integer.MAX_VALUE / 4)).intValue();
    }
}
