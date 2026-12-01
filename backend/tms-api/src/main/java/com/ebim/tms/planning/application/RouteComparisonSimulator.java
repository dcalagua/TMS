package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.PlanningProposal.ProposedTrip;
import com.ebim.tms.planning.application.RouteComparisonProblem.BaselineRoute;
import com.ebim.tms.planning.application.RouteComparisonProblem.Stop;
import com.ebim.tms.planning.application.RouteComparisonResult.Route;
import com.ebim.tms.planning.application.RouteComparisonResult.Side;
import com.ebim.tms.planning.application.optimization.RouteOptimizationProperties;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.OrderAmounts;
import com.ebim.tms.shared.reference.PlannableOrder;
import com.ebim.tms.shared.reference.RoutingPort;
import com.ebim.tms.shared.reference.VehicleCapacityReference;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * "Drivin vs EBIM": somebody else's routes measured, and re-planned by {@code OPTIMIZED_VRP_V1}, on one
 * ruler - in memory, the way the fleet simulator (ADR-040) plans a day without writing it.
 *
 * <ul>
 *   <li><b>Writes nothing.</b> The stops become {@link PlannableOrder}s, their places
 *       {@link MasterReference}s and the competitor's vehicles {@link VehicleCapacityReference}s that
 *       live for this call only, under name-based ids. The travel matrix is resolved inside a
 *       read-only transaction, so the routing cache is read but never written.</li>
 *   <li><b>One ruler.</b> Both plans are driven by {@link ProposalMeter} over the same
 *       {@link TravelMatrix}, service times and shift: open routes from the depot, late = arriving
 *       after the window closes. The competitor's own kilometres are carried beside ours and never
 *       compared on.</li>
 *   <li><b>Same fleet.</b> EBIM gets exactly the competitor's vehicles - one per route, with the
 *       file's capacities, or when the file has none the heaviest route's load as every vehicle's
 *       capacity - and decides how many of them to use.</li>
 *   <li><b>Bounded.</b> At most {@value #MAX_STOPS} stops and {@value #MAX_PLACES} distinct places;
 *       the search is capped at {@code min(configured ceiling, 60 s)}.</li>
 * </ul>
 */
@Service
public class RouteComparisonSimulator {

    public static final int MAX_STOPS = 2_000;
    public static final int MAX_PLACES = 600;
    /** Above this many places the matrix is the local estimate, not a cache round trip per pair. */
    static final int ROUTED_PLACES_LIMIT = 250;
    static final Duration MAX_SEARCH = Duration.ofSeconds(60);

    public static final String CAPACITY_FROM_FILE = "FILE";
    public static final String CAPACITY_LARGEST_ROUTE = "LARGEST_ROUTE_LOAD";
    public static final String CAPACITY_NONE = "NONE";

    private final OptimizedVrpPlanningEngine engine;
    private final PlanningTravelResolver travelResolver;
    private final RoutingPort routingPort;
    private final RouteOptimizationProperties optimization;
    private final TransactionTemplate readOnly;

    public RouteComparisonSimulator(OptimizedVrpPlanningEngine engine, PlanningTravelResolver travelResolver,
            RoutingPort routingPort, RouteOptimizationProperties optimization,
            PlatformTransactionManager transactionManager) {
        this.engine = engine;
        this.travelResolver = travelResolver;
        this.routingPort = routingPort;
        this.optimization = optimization;
        this.readOnly = new TransactionTemplate(transactionManager);
        this.readOnly.setReadOnly(true);
    }

    public RouteComparisonResult compare(UUID companyId, RouteComparisonProblem problem) {
        Prepared prepared = prepare(problem);
        TravelMatrix travel = resolveTravel(companyId, prepared);
        PlanningInput input = prepared.inputWith(travel);

        List<ProposedTrip> baselineTrips = prepared.baselineTrips();
        Side baseline = side(input, prepared, baselineTrips, 0, true);

        Duration ceiling = optimization.timeLimitFor(input.orders().size());
        if (ceiling.compareTo(MAX_SEARCH) > 0) {
            ceiling = MAX_SEARCH;
        }
        long started = System.nanoTime();
        PlanningProposal proposal = engine.plan(input, ceiling);
        long millis = (System.nanoTime() - started) / 1_000_000;
        Side ebim = side(input, prepared, proposal.trips(), proposal.unplanned().size(), false);

        return new RouteComparisonResult(baseline, ebim, travel.anyEstimated(), prepared.capacitySource(),
                proposal.engine(), millis);
    }

    // --- preparing the in-memory day ------------------------------------------------------------

    /** The problem as planning vocabulary, before distances. Package-private for the tests. */
    record Prepared(UUID depotId, Map<UUID, MasterReference> places, List<PlannableOrder> orders,
            Map<String, PlannableOrder> orderByStop, Map<UUID, Integer> serviceMinutes,
            List<VehicleCapacityReference> vehicles, Map<UUID, BaselineRoute> routeByVehicle,
            Map<UUID, String> stopKeyByOrder, String capacitySource, List<ProposedTrip> baselineTrips) {

        PlanningInput inputWith(TravelMatrix travel) {
            return new PlanningInput(depotId, LocalDate.now(), orders, vehicles, List.of(), travel, serviceMinutes,
                    PlanningShift.DEFAULT, Map.of());
        }
    }

    static Prepared prepare(RouteComparisonProblem problem) {
        if (problem.stops().isEmpty()) {
            throw new InvalidRequestException("No stop of the file has coordinates; there is nothing to compare.");
        }
        if (problem.stops().size() > MAX_STOPS) {
            throw new InvalidRequestException("The comparison accepts at most " + MAX_STOPS + " stops.");
        }
        if (problem.routes().isEmpty()) {
            throw new InvalidRequestException("The file has no route to compare against.");
        }
        if (problem.depotLatitude() == null || problem.depotLongitude() == null) {
            throw new InvalidRequestException("The comparison needs the depot's coordinates.");
        }

        UUID depotId = id("depot");
        Map<UUID, MasterReference> places = new LinkedHashMap<>();
        places.put(depotId, new MasterReference(depotId, "DEPOT", "Depósito", problem.depotLatitude(),
                problem.depotLongitude(), null));
        Map<String, UUID> placeByPoint = new HashMap<>();
        Map<UUID, Integer> serviceMinutes = new HashMap<>();
        List<PlannableOrder> orders = new ArrayList<>();
        Map<String, PlannableOrder> orderByStop = new LinkedHashMap<>();
        Map<UUID, String> stopKeyByOrder = new HashMap<>();
        int sequence = 0;
        for (Stop stop : problem.stops()) {
            if (orderByStop.containsKey(stop.key())) {
                throw new InvalidRequestException("Stop " + stop.key() + " appears twice.");
            }
            String point = stop.latitude().setScale(5, RoundingMode.HALF_UP).toPlainString() + ","
                    + stop.longitude().setScale(5, RoundingMode.HALF_UP).toPlainString();
            UUID placeId = placeByPoint.computeIfAbsent(point, key -> {
                UUID created = id("place:" + key);
                places.put(created, new MasterReference(created, stop.customerCode(), stop.customerName(),
                        stop.latitude(), stop.longitude(), stop.address()));
                return created;
            });
            serviceMinutes.merge(placeId, Math.max(0, stop.serviceMinutes()), Math::max);
            UUID orderId = id("stop:" + stop.key());
            PlannableOrder order = new PlannableOrder(orderId, String.format("S%05d", ++sequence), depotId, placeId,
                    stop.customerName(), stop.customerCode(), null, "NORMAL", stop.windowStart(), stop.windowEnd(),
                    nonNull(stop.weightKg()), nonNull(stop.volumeM3()), BigDecimal.ZERO, "DRIVIN", stop.key(),
                    OrderAmounts.NONE);
            orders.add(order);
            orderByStop.put(stop.key(), order);
            stopKeyByOrder.put(orderId, stop.key());
        }
        if (places.size() - 1 > MAX_PLACES) {
            throw new InvalidRequestException("The comparison accepts at most " + MAX_PLACES + " distinct places.");
        }

        // The competitor's fleet: one vehicle per route.
        boolean fileCapacities = problem.routes().stream().anyMatch(route -> route.capacityKg() != null
                || route.capacityM3() != null);
        BigDecimal largestKg = BigDecimal.ZERO;
        BigDecimal largestM3 = BigDecimal.ZERO;
        for (BaselineRoute route : problem.routes()) {
            BigDecimal kg = BigDecimal.ZERO;
            BigDecimal m3 = BigDecimal.ZERO;
            for (String key : route.stopKeys()) {
                PlannableOrder order = orderByStop.get(key);
                if (order != null) {
                    kg = kg.add(order.totalWeightKg());
                    m3 = m3.add(order.totalVolumeM3());
                }
            }
            largestKg = largestKg.max(kg);
            largestM3 = largestM3.max(m3);
        }
        String capacitySource = fileCapacities ? CAPACITY_FROM_FILE
                : largestKg.signum() > 0 || largestM3.signum() > 0 ? CAPACITY_LARGEST_ROUTE : CAPACITY_NONE;

        List<VehicleCapacityReference> vehicles = new ArrayList<>();
        Map<UUID, BaselineRoute> routeByVehicle = new LinkedHashMap<>();
        List<ProposedTrip> baselineTrips = new ArrayList<>();
        for (BaselineRoute route : problem.routes()) {
            UUID vehicleId = id("vehicle:" + route.routeId());
            if (routeByVehicle.containsKey(vehicleId)) {
                throw new InvalidRequestException("Route " + route.routeId() + " appears twice.");
            }
            BigDecimal kg = switch (capacitySource) {
                case CAPACITY_FROM_FILE -> route.capacityKg();
                case CAPACITY_LARGEST_ROUTE -> largestKg.signum() > 0 ? largestKg : null;
                default -> null;
            };
            BigDecimal m3 = switch (capacitySource) {
                case CAPACITY_FROM_FILE -> route.capacityM3();
                case CAPACITY_LARGEST_ROUTE -> largestM3.signum() > 0 ? largestM3 : null;
                default -> null;
            };
            String label = route.vehicleLabel() == null ? route.routeId() : route.vehicleLabel();
            vehicles.add(new VehicleCapacityReference(vehicleId, label, label, null, null, null, null, kg, m3, null,
                    true, "AVAILABLE"));
            routeByVehicle.put(vehicleId, route);

            List<UUID> orderIds = new ArrayList<>();
            LinkedHashSet<UUID> stops = new LinkedHashSet<>();
            for (String key : route.stopKeys()) {
                PlannableOrder order = orderByStop.get(key);
                if (order != null) {
                    orderIds.add(order.id());
                    stops.add(order.destinationId());
                }
            }
            if (!orderIds.isEmpty()) {
                baselineTrips.add(new ProposedTrip(vehicleId, null, orderIds, List.copyOf(stops), null));
            }
        }
        vehicles.sort(Comparator.comparing(VehicleCapacityReference::maxWeightKg,
                Comparator.nullsLast(Comparator.reverseOrder())));

        return new Prepared(depotId, places, orders, orderByStop, serviceMinutes, vehicles, routeByVehicle,
                stopKeyByOrder, capacitySource, baselineTrips);
    }

    private TravelMatrix resolveTravel(UUID companyId, Prepared prepared) {
        List<UUID> ids = List.copyOf(prepared.places().keySet());
        if (ids.size() <= ROUTED_PLACES_LIMIT) {
            // Read-only: routing answers from its cache and its provider but writes no cache row.
            TravelMatrix routed = readOnly.execute(status -> travelResolver.resolve(companyId, ids, prepared.places()));
            if (routed != null && routed != TravelMatrix.EMPTY) {
                return routed;
            }
        }
        return localMatrix(routingPort, ids, prepared.places());
    }

    /** Every pair on the local geodesic estimate (uncached, marked estimated). */
    static TravelMatrix localMatrix(RoutingPort routing, List<UUID> ids, Map<UUID, MasterReference> places) {
        TravelMatrix.Builder builder = new TravelMatrix.Builder();
        for (UUID from : ids) {
            MasterReference origin = places.get(from);
            GeoPoint a = GeoPoint.of(origin.latitude(), origin.longitude());
            for (UUID to : ids) {
                if (from.equals(to)) {
                    continue;
                }
                MasterReference destination = places.get(to);
                GeoPoint b = GeoPoint.of(destination.latitude(), destination.longitude());
                if (a != null && b != null) {
                    routing.quickEstimate(a, b).ifPresent(estimate -> builder.add(from, to, estimate));
                }
            }
        }
        return builder.build();
    }

    // --- measuring a plan -----------------------------------------------------------------------

    static Side side(PlanningInput input, Prepared prepared, List<ProposedTrip> trips, int unplanned,
            boolean baseline) {
        Map<UUID, PlannableOrder> orders = new HashMap<>();
        input.orders().forEach(order -> orders.put(order.id(), order));
        Map<UUID, VehicleCapacityReference> vehicles = new HashMap<>();
        input.vehicles().forEach(vehicle -> vehicles.put(vehicle.id(), vehicle));

        List<Route> routes = new ArrayList<>();
        BigDecimal totalKm = BigDecimal.ZERO;
        long totalMinutes = 0;
        int late = 0;
        int stops = 0;
        BigDecimal reported = null;
        List<BigDecimal> utilisations = new ArrayList<>();
        int index = 0;
        for (ProposedTrip trip : trips) {
            index++;
            ProposalMeter.Run run = ProposalMeter.drive(input, input.originOf(trip.vehicleId()),
                    trip.stopLocationIds());
            int routeLate = 0;
            BigDecimal load = BigDecimal.ZERO;
            List<String> stopKeys = new ArrayList<>();
            for (UUID orderId : trip.orderIds()) {
                PlannableOrder order = orders.get(orderId);
                if (order == null) {
                    continue;
                }
                stopKeys.add(prepared.stopKeyByOrder().get(orderId));
                load = load.add(order.totalWeightKg());
                Long arrival = run.arrivalByStop().get(order.destinationId());
                if (order.requestedWindowEnd() != null && arrival != null && arrival > 0
                        && input.shift().clockAfter(arrival).isAfter(order.requestedWindowEnd())) {
                    routeLate++;
                }
            }
            VehicleCapacityReference vehicle = vehicles.get(trip.vehicleId());
            BigDecimal utilisation = vehicle == null ? null : percent(load, vehicle.maxWeightKg());
            if (utilisation != null) {
                utilisations.add(utilisation);
            }
            List<BigDecimal[]> path = new ArrayList<>();
            path.add(point(prepared.places().get(input.originOf(trip.vehicleId()))));
            for (UUID stop : trip.stopLocationIds()) {
                path.add(point(prepared.places().get(stop)));
            }
            BaselineRoute source = prepared.routeByVehicle().get(trip.vehicleId());
            String vehicleLabel = vehicle == null ? null : vehicle.code();
            String routeId = baseline && source != null ? source.routeId() : "EBIM-" + index;
            BigDecimal reportedKm = baseline && source != null ? source.reportedKm() : null;
            if (reportedKm != null) {
                reported = reported == null ? reportedKm : reported.add(reportedKm);
            }
            BigDecimal km = run.km().setScale(1, RoundingMode.HALF_UP);
            routes.add(new Route(routeId, vehicleLabel, stopKeys.size(), km, run.minutes(), routeLate, load,
                    utilisation, reportedKm, stopKeys, path));
            totalKm = totalKm.add(run.km());
            totalMinutes += run.minutes();
            late += routeLate;
            stops += stopKeys.size();
        }
        int vehiclesUsed = (int) trips.stream().map(ProposedTrip::vehicleId).filter(Objects::nonNull).distinct()
                .count();
        return new Side(vehiclesUsed, stops, unplanned, totalKm.setScale(1, RoundingMode.HALF_UP), totalMinutes,
                late, PlanningKpis.averagePercent(utilisations), reported, routes);
    }

    private static BigDecimal[] point(MasterReference place) {
        return place == null ? new BigDecimal[0] : new BigDecimal[] {place.latitude(), place.longitude()};
    }

    private static BigDecimal percent(BigDecimal used, BigDecimal limit) {
        if (limit == null || limit.signum() <= 0) {
            return null;
        }
        return used.multiply(BigDecimal.valueOf(100)).divide(limit, 1, RoundingMode.HALF_UP);
    }

    private static BigDecimal nonNull(BigDecimal value) {
        return value == null || value.signum() < 0 ? BigDecimal.ZERO : value;
    }

    private static UUID id(String name) {
        return UUID.nameUUIDFromBytes(("drivin-comparison:" + name).getBytes(StandardCharsets.UTF_8));
    }
}
