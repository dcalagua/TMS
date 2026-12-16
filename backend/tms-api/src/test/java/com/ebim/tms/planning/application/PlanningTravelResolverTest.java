package com.ebim.tms.planning.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.planning.application.PlanningProposal.ProposedTrip;
import com.ebim.tms.planning.application.optimization.RouteOptimizationProperties;
import com.ebim.tms.planning.infrastructure.JspritRouteSequenceOptimizer;
import com.ebim.tms.routing.application.RoutingProperties;
import com.ebim.tms.routing.infrastructure.LocalGeodesicRoutingProvider;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.OrderAmounts;
import com.ebim.tms.shared.reference.PlannableOrder;
import com.ebim.tms.shared.reference.RoutingPort;
import com.ebim.tms.shared.reference.TravelEstimate;
import com.ebim.tms.shared.reference.VehicleCapacityReference;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Places that share a point - the stalls of a market - are each in the matrix, zero kilometres from
 * one another and as far from everything else as the point is. Before, only the first stall was:
 * the rest were "unknown", which reads as zero km from everywhere, depot included.
 */
class PlanningTravelResolverTest {

    private static final LocalGeodesicRoutingProvider GEODESIC = new LocalGeodesicRoutingProvider(
            new RoutingProperties(null, null, null, null, null, null, null, null), Clock.systemUTC());

    /** No vendor and an empty cache: every leg is the local estimate. */
    private static final RoutingPort LOCAL = new RoutingPort() {
        @Override
        public Optional<TravelEstimate> estimate(UUID companyId, GeoPoint origin, GeoPoint destination) {
            return GEODESIC.estimate(origin, destination);
        }

        @Override
        public Map<Leg, TravelEstimate> matrix(UUID companyId, List<GeoPoint> origins, List<GeoPoint> destinations) {
            return GEODESIC.matrix(origins, destinations);
        }

        @Override
        public Optional<TravelEstimate> quickEstimate(GeoPoint origin, GeoPoint destination) {
            return GEODESIC.estimate(origin, destination);
        }
    };

    private static final UUID COMPANY = id("company");
    private static final UUID ORIGIN = id("origin");
    private static final LocalDate DATE = LocalDate.of(2026, 12, 2);

    private final PlanningTravelResolver resolver = new PlanningTravelResolver(LOCAL);
    private final Map<UUID, MasterReference> places = new LinkedHashMap<>();

    private static UUID id(String label) {
        return UUID.nameUUIDFromBytes(label.getBytes(StandardCharsets.UTF_8));
    }

    private UUID place(String code, String latitude, String longitude) {
        UUID id = id(code);
        places.put(id, new MasterReference(id, code, code, new BigDecimal(latitude), new BigDecimal(longitude), null));
        return id;
    }

    @Test
    @DisplayName("every stall of a market is in the matrix: zero km apart, as far from the depot as the market")
    void colocatedPlacesShareTheirPointsLegs() {
        place("origin", "-12.270000", "-76.870000");
        UUID first = place("stall-1", "-12.054500", "-77.017000");
        UUID second = place("stall-2", "-12.0545", "-77.017");  // same point, another scale
        UUID shop = place("shop", "-12.120000", "-77.030000");

        TravelMatrix matrix = resolver.resolve(COMPANY, List.of(ORIGIN, first, second, shop), places);

        assertThat(matrix.knows(first, second)).isTrue();
        assertThat(matrix.distanceKm(first, second)).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(matrix.knows(ORIGIN, second)).isTrue();
        assertThat(matrix.distanceKm(ORIGIN, second)).isEqualByComparingTo(matrix.distanceKm(ORIGIN, first));
        assertThat(matrix.distanceKm(ORIGIN, second)).isGreaterThan(BigDecimal.TEN);
        assertThat(matrix.distanceKm(second, shop)).isEqualByComparingTo(matrix.distanceKm(first, shop));
    }

    @Test
    @DisplayName("a market of 15 stalls goes on one truck, visited one after another")
    void aMarketsStallsStayTogether() {
        place("origin", "-12.270000", "-76.870000");
        List<PlannableOrder> orders = new ArrayList<>();
        List<UUID> ids = new ArrayList<>(List.of(ORIGIN));
        for (int i = 1; i <= 15; i++) {
            UUID stall = place("stall-" + i, "-12.054500", "-77.017000");
            ids.add(stall);
            orders.add(order("MKT-" + i, stall, 40));
        }
        // Shops scattered on two sides of the city, so a truck has something else to do.
        for (int i = 0; i < 12; i++) {
            UUID shop = i % 2 == 0
                    ? place("north-" + i, String.valueOf(-11.95 - i * 0.004), String.valueOf(-77.06 + i * 0.003))
                    : place("south-" + i, String.valueOf(-12.18 - i * 0.004), String.valueOf(-76.97 + i * 0.003));
            ids.add(shop);
            orders.add(order("SHOP-" + i, shop, 150));
        }
        TravelMatrix matrix = resolver.resolve(COMPANY, ids, places);
        PlanningInput input = new PlanningInput(ORIGIN, DATE, orders,
                List.of(vehicle("T1", 1500), vehicle("T2", 1500), vehicle("T3", 1500)), List.of(), matrix, Map.of(),
                new PlanningShift(LocalTime.of(6, 0), Duration.ofHours(10)));

        PlanningProposal proposal = new OptimizedVrpPlanningEngine(new JspritRouteSequenceOptimizer(),
                new RouteOptimizationProperties(1500, 300, Duration.ofMinutes(5), 4711L, 50.0)).plan(input);

        assertThat(proposal.unplanned()).isEmpty();
        List<ProposedTrip> withStalls = proposal.trips().stream()
                .filter(trip -> trip.orderIds().contains(id("MKT-1"))).toList();
        assertThat(withStalls).hasSize(1);
        ProposedTrip trip = withStalls.getFirst();
        for (int i = 1; i <= 15; i++) {
            assertThat(trip.orderIds()).contains(id("MKT-" + i));
        }
        // Consecutive: the 15 stalls form one unbroken run in the visiting order.
        List<UUID> stops = trip.stopLocationIds();
        int firstStall = -1;
        int lastStall = -1;
        for (int index = 0; index < stops.size(); index++) {
            if (places.get(stops.get(index)).code().startsWith("stall-")) {
                firstStall = firstStall < 0 ? index : firstStall;
                lastStall = index;
            }
        }
        assertThat(lastStall - firstStall + 1).isEqualTo(15);
    }

    @Test
    @DisplayName("stalls a few metres apart are one site too: one truck, one after another")
    void nearbyStallsStayTogether() {
        place("origin", "-12.270000", "-76.870000");
        List<PlannableOrder> orders = new ArrayList<>();
        List<UUID> ids = new ArrayList<>(List.of(ORIGIN));
        for (int i = 1; i <= 15; i++) {
            // ~0-30 m apart around the market's door.
            UUID stall = place("stall-" + i, String.valueOf(-12.054600 + (i % 4) * 0.0001),
                    String.valueOf(-76.970700 + (i % 3) * 0.0001));
            ids.add(stall);
            orders.add(order("MKT-" + i, stall, 40));
        }
        for (int i = 0; i < 12; i++) {
            UUID shop = place("shop-" + i, String.valueOf(-11.95 - i * 0.01), String.valueOf(-77.06 + i * 0.006));
            ids.add(shop);
            orders.add(order("SHOP-" + i, shop, 150));
        }
        PlanningProposal proposal = plan(orders, ids, List.of(vehicle("T1", 1500), vehicle("T2", 1500), vehicle("T3", 1500)));

        assertThat(proposal.trips().stream().filter(trip -> trip.orderIds().contains(id("MKT-1"))).toList())
                .singleElement()
                .satisfies(trip -> assertThat(trip.orderIds()).contains(id("MKT-15"), id("MKT-7")));
    }

    @Test
    @DisplayName("a site bigger than any truck is still served, split across trucks")
    void aSiteBiggerThanATruckIsSplit() {
        place("origin", "-12.270000", "-76.870000");
        List<PlannableOrder> orders = new ArrayList<>();
        List<UUID> ids = new ArrayList<>(List.of(ORIGIN));
        for (int i = 1; i <= 15; i++) {
            UUID stall = place("stall-" + i, "-12.054500", "-77.017000");
            ids.add(stall);
            orders.add(order("MKT-" + i, stall, 200));  // 3 000 kg in all, trucks of 1 500 kg
        }
        PlanningProposal proposal = plan(orders, ids, List.of(vehicle("T1", 1500), vehicle("T2", 1500), vehicle("T3", 1500)));

        assertThat(proposal.unplanned()).isEmpty();
        assertThat(proposal.trips()).hasSizeGreaterThanOrEqualTo(2);
    }

    private PlanningProposal plan(List<PlannableOrder> orders, List<UUID> ids, List<VehicleCapacityReference> fleet) {
        TravelMatrix matrix = resolver.resolve(COMPANY, ids, places);
        PlanningInput input = new PlanningInput(ORIGIN, DATE, orders, fleet, List.of(), matrix, Map.of(),
                new PlanningShift(LocalTime.of(6, 0), Duration.ofHours(10)));
        return new OptimizedVrpPlanningEngine(new JspritRouteSequenceOptimizer(),
                new RouteOptimizationProperties(1500, 300, Duration.ofMinutes(5), 4711L, 50.0)).plan(input);
    }

    private static PlannableOrder order(String number, UUID destination, double weightKg) {
        return new PlannableOrder(id(number), number, ORIGIN, destination, null, null, DATE, "NORMAL",
                null, null, BigDecimal.valueOf(weightKg), BigDecimal.ONE, BigDecimal.ONE, null, null, OrderAmounts.NONE);
    }

    private static VehicleCapacityReference vehicle(String code, double maxWeightKg) {
        return new VehicleCapacityReference(id(code), code, "PLT-" + code, null, null, id("type"), "TYPE",
                BigDecimal.valueOf(maxWeightKg), BigDecimal.valueOf(1000), 1000, true, "AVAILABLE");
    }
}
