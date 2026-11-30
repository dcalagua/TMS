package com.ebim.tms.planning.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.planning.application.PlanningProposal.ProposedTrip;
import com.ebim.tms.planning.application.PlanningProposal.UnplannedReason;
import com.ebim.tms.planning.application.optimization.RouteOptimizationProperties;
import com.ebim.tms.planning.infrastructure.JspritRouteSequenceOptimizer;
import com.ebim.tms.shared.reference.OrderAmounts;
import com.ebim.tms.shared.reference.PlannableOrder;
import com.ebim.tms.shared.reference.RoutingSource;
import com.ebim.tms.shared.reference.TravelEstimate;
import com.ebim.tms.shared.reference.VehicleCapacityReference;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code OPTIMIZED_VRP_V1} on its own and against {@code HEURISTIC_V1} and {@code PLANNING_V2}
 * (ADR-034), on fixtures every engine gets identically and measured with one ruler
 * ({@link ProposalMeter}).
 *
 * <p>The headline fixture is the day the optimiser exists for: two clusters of customers, north and
 * east of the depot, whose orders arrive interleaved. The corridor engines load trucks in order
 * number and send each one zig-zagging between both clusters; the optimiser gives each cluster its
 * own truck.
 */
class OptimizedVrpPlanningEngineTest {

    private static final UUID ORIGIN = id("origin");
    private static final LocalDate DATE = LocalDate.of(2026, 12, 1);
    /** Fixed: the iteration bound ends every search here, so the answers are machine-independent. */
    private static final RouteOptimizationProperties SETTINGS =
            new RouteOptimizationProperties(1500, 300, Duration.ofMinutes(5), 4711L, 50.0);

    private final OptimizedVrpPlanningEngine optimized =
            new OptimizedVrpPlanningEngine(new JspritRouteSequenceOptimizer(), SETTINGS);
    private final HeuristicPlanningEngine v1 = new HeuristicPlanningEngine();
    private final PlanningEngineV2 v2 = new PlanningEngineV2();

    private static UUID id(String label) {
        return UUID.nameUUIDFromBytes(label.getBytes(StandardCharsets.UTF_8));
    }

    private static PlannableOrder order(String number, UUID destination, double weightKg, LocalTime windowStart,
            LocalTime windowEnd) {
        return new PlannableOrder(id(number), number, ORIGIN, destination, null, null, DATE, "NORMAL",
                windowStart, windowEnd, BigDecimal.valueOf(weightKg), BigDecimal.ONE, BigDecimal.ONE, null, null,
                OrderAmounts.NONE);
    }

    private static VehicleCapacityReference vehicle(String code, double maxWeightKg) {
        return new VehicleCapacityReference(id(code), code, "PLT-" + code, null, null, id("type"), "TYPE",
                BigDecimal.valueOf(maxWeightKg), BigDecimal.valueOf(1000), 1000, true, "AVAILABLE");
    }

    private static TravelEstimate leg(double km) {
        // 30 km/h in the city: two minutes a kilometre.
        return TravelEstimate.computed(BigDecimal.valueOf(km).setScale(3, java.math.RoundingMode.HALF_UP),
                Duration.ofMinutes(Math.round(km * 2)), "TEST", RoutingSource.PROVIDER,
                OffsetDateTime.parse("2026-12-01T06:00:00Z"));
    }

    /** Places on a plane, km apart by straight line; the matrix every engine is handed. */
    private static final class Plane {

        final Map<UUID, double[]> at = new HashMap<>();

        Plane() {
            at.put(ORIGIN, new double[] {0, 0});
        }

        UUID place(String label, double x, double y) {
            UUID id = id(label);
            at.put(id, new double[] {x, y});
            return id;
        }

        TravelMatrix matrix() {
            TravelMatrix.Builder builder = new TravelMatrix.Builder();
            at.forEach((from, a) -> at.forEach((to, b) -> {
                if (!from.equals(to)) {
                    builder.add(from, to, leg(Math.hypot(a[0] - b[0], a[1] - b[1])));
                }
            }));
            return builder.build();
        }
    }

    private static final class TwoClusters {

        final Plane plane = new Plane();
        final List<UUID> north = new ArrayList<>();
        final List<UUID> east = new ArrayList<>();
        final List<PlannableOrder> orders = new ArrayList<>();

        TwoClusters() {
            for (int i = 0; i < 6; i++) {
                north.add(plane.place("north-" + i, (i % 3) * 2.0, 18 + (i / 3) * 2.0));
                east.add(plane.place("east-" + i, 18 + (i / 3) * 2.0, (i % 3) * 2.0));
            }
            // Interleaved in order number: N0, E0, N1, E1, ... - how a day's orders really arrive.
            for (int i = 0; i < 6; i++) {
                orders.add(order(String.format("TO-%02d", 2 * i), north.get(i), 250, null, null));
                orders.add(order(String.format("TO-%02d", 2 * i + 1), east.get(i), 250, null, null));
            }
        }

        PlanningInput input(List<VehicleCapacityReference> fleet) {
            return new PlanningInput(ORIGIN, DATE, orders, fleet, List.of(), plane.matrix(), Map.of(),
                    new PlanningShift(LocalTime.of(6, 0), Duration.ofHours(10)));
        }
    }

    private static List<VehicleCapacityReference> threeTrucks() {
        return List.of(vehicle("T1", 1500), vehicle("T2", 1500), vehicle("T3", 1500));
    }

    @Test
    @DisplayName("two interleaved clusters: the optimiser gives each its own truck and drives far less")
    void beatsTheCorridorEnginesOnKilometres() {
        TwoClusters day = new TwoClusters();
        PlanningInput input = day.input(threeTrucks());

        PlanningProposal fromOptimized = optimized.plan(input);
        PlanningProposal fromV1 = v1.plan(input);
        PlanningProposal fromV2 = v2.plan(input);

        PlanningKpis optimizedKpis = ProposalMeter.measure(input, fromOptimized.trips(), fromOptimized.unplanned().size());
        PlanningKpis v1Kpis = ProposalMeter.measure(input, fromV1.trips(), fromV1.unplanned().size());
        PlanningKpis v2Kpis = ProposalMeter.measure(input, fromV2.trips(), fromV2.unplanned().size());

        System.out.printf("two-clusters km: V1=%s V2=%s OPTIMIZED=%s; trips V1=%d V2=%d OPT=%d%n",
                v1Kpis.totalDistanceKm(), v2Kpis.totalDistanceKm(), optimizedKpis.totalDistanceKm(),
                v1Kpis.trips(), v2Kpis.trips(), optimizedKpis.trips());

        assertThat(fromOptimized.unplanned()).isEmpty();
        assertThat(optimizedKpis.plannedOrders()).isEqualTo(12);
        // Each truck stays inside one cluster.
        for (ProposedTrip trip : fromOptimized.trips()) {
            boolean allNorth = day.north.containsAll(trip.stopLocationIds());
            boolean allEast = day.east.containsAll(trip.stopLocationIds());
            assertThat(allNorth || allEast).as("trip %s mixes clusters", trip.vehicleId()).isTrue();
        }
        assertThat(optimizedKpis.trips()).isLessThanOrEqualTo(v1Kpis.trips());
        // Materially fewer kilometres than both corridor engines - at least a quarter fewer than V1.
        assertThat(optimizedKpis.totalDistanceKm()).isLessThan(v2Kpis.totalDistanceKm());
        assertThat(optimizedKpis.totalDistanceKm())
                .isLessThan(v1Kpis.totalDistanceKm().multiply(BigDecimal.valueOf(0.75)));
        // The engine's own KPIs are the meter's.
        assertThat(fromOptimized.kpis().totalDistanceKm()).isEqualByComparingTo(optimizedKpis.totalDistanceKm());
    }

    @Test
    @DisplayName("no truck is loaded past its capacity")
    void respectsCapacity() {
        TwoClusters day = new TwoClusters();
        List<VehicleCapacityReference> small = List.of(vehicle("S1", 700), vehicle("S2", 700), vehicle("S3", 700),
                vehicle("S4", 700), vehicle("S5", 700));
        PlanningProposal proposal = optimized.plan(day.input(small));

        for (ProposedTrip trip : proposal.trips()) {
            assertThat(trip.orderIds().size()).as("700 kg takes two 250 kg orders").isLessThanOrEqualTo(2);
        }
        // Five trucks x two orders = ten; two are left for want of a vehicle, and said so.
        assertThat(proposal.trips().stream().mapToInt(trip -> trip.orderIds().size()).sum()).isEqualTo(10);
        assertThat(proposal.unplanned()).hasSize(2)
                .allMatch(unplanned -> unplanned.reason() == UnplannedReason.NO_VEHICLE_AVAILABLE);
    }

    @Test
    @DisplayName("a far customer with an early window is served first, on time")
    void honoursTimeWindows() {
        Plane plane = new Plane();
        UUID near = plane.place("near", -10, 0);
        UUID mid = plane.place("mid", -15, 0);
        UUID far = plane.place("far", 30, 0);
        // Depart 06:00. The far stop (60 min away, the other way) closes at 07:15; the near ones
        // open at 08:00 - so the only on-time tour starts with the far one.
        List<PlannableOrder> orders = List.of(
                order("TO-1", near, 100, LocalTime.of(8, 0), LocalTime.of(12, 0)),
                order("TO-2", mid, 100, LocalTime.of(8, 0), LocalTime.of(12, 0)),
                order("TO-3", far, 100, null, LocalTime.of(7, 15)));
        PlanningInput input = new PlanningInput(ORIGIN, DATE, orders, List.of(vehicle("T1", 1000)), List.of(),
                plane.matrix(), Map.of(), new PlanningShift(LocalTime.of(6, 0), Duration.ofHours(10)));

        PlanningProposal proposal = optimized.plan(input);

        assertThat(proposal.trips()).singleElement()
                .satisfies(trip -> assertThat(trip.stopLocationIds().getFirst()).isEqualTo(far));
        assertThat(proposal.kpis().lateOrders()).isZero();
        // Nearest-neighbour V2 goes near first and is late at the far customer.
        assertThat(ProposalMeter.measure(input, v2.plan(input).trips(), 0).lateOrders()).isEqualTo(1);
    }

    @Test
    @DisplayName("a stop that cannot be driven inside the shift is refused with EXCEEDS_SHIFT")
    void refusesWhatTheShiftCannotHold() {
        Plane plane = new Plane();
        UUID near = plane.place("near", 5, 0);
        UUID remote = plane.place("remote", 400, 0);
        List<PlannableOrder> orders = List.of(order("TO-1", near, 100, null, null),
                order("TO-2", remote, 100, null, null));
        PlanningInput input = new PlanningInput(ORIGIN, DATE, orders, List.of(vehicle("T1", 1000)), List.of(),
                plane.matrix(), Map.of(), new PlanningShift(LocalTime.of(6, 0), Duration.ofHours(8)));

        PlanningProposal proposal = optimized.plan(input);

        assertThat(proposal.unplanned()).singleElement()
                .satisfies(unplanned -> assertThat(unplanned.reason()).isEqualTo(UnplannedReason.EXCEEDS_SHIFT));
    }

    @Test
    @DisplayName("too big for every truck, or no fleet at all, are reported like the other engines do")
    void reportsTheSameReasonsAsTheOtherEngines() {
        TwoClusters day = new TwoClusters();
        List<PlannableOrder> withHuge = new ArrayList<>(day.orders);
        withHuge.add(order("TO-99", day.north.getFirst(), 99_000, null, null));
        PlanningInput input = new PlanningInput(ORIGIN, DATE, withHuge, threeTrucks(), List.of(),
                day.plane.matrix(), Map.of(), PlanningShift.DEFAULT);

        assertThat(optimized.plan(input).unplanned()).singleElement()
                .satisfies(unplanned -> assertThat(unplanned.reason()).isEqualTo(UnplannedReason.EXCEEDS_LARGEST_VEHICLE));
        assertThat(optimized.plan(day.input(List.of())).unplanned())
                .hasSize(12).allMatch(unplanned -> unplanned.reason() == UnplannedReason.NO_FLEET);
    }

    @Test
    @DisplayName("the same day plans the same way twice")
    void isDeterministic() {
        TwoClusters day = new TwoClusters();
        PlanningInput input = day.input(threeTrucks());

        assertThat(optimized.plan(input).trips()).isEqualTo(optimized.plan(input).trips());
    }

    @Test
    @DisplayName("with no distances at all it still places every order")
    void toleratesAnEmptyMatrix() {
        TwoClusters day = new TwoClusters();
        PlanningInput input = new PlanningInput(ORIGIN, DATE, day.orders, threeTrucks(), List.of());

        PlanningProposal proposal = optimized.plan(input);

        assertThat(proposal.unplanned()).isEmpty();
        assertThat(proposal.trips().stream().mapToInt(trip -> trip.orderIds().size()).sum()).isEqualTo(12);
    }
}
