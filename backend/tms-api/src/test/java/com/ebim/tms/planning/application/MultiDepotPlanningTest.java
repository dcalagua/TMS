package com.ebim.tms.planning.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.planning.application.optimization.RouteOptimizationProperties;
import com.ebim.tms.planning.infrastructure.JspritRouteSequenceOptimizer;
import com.ebim.tms.shared.reference.OrderAmounts;
import com.ebim.tms.shared.reference.PlannableOrder;
import com.ebim.tms.shared.reference.RoutingSource;
import com.ebim.tms.shared.reference.TravelEstimate;
import com.ebim.tms.shared.reference.VehicleCapacityReference;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Multi-depot planning (ADR-034 scale addendum): a vehicle may leave from a depot other than the
 * run's origin, the optimiser plans it from there, and every measurement drives it from there.
 */
class MultiDepotPlanningTest {

    private static final UUID LURIN = SyntheticPlanningDay.id("lurin");
    private static final UUID CALLAO = SyntheticPlanningDay.id("callao");

    private final OptimizedVrpPlanningEngine engine = new OptimizedVrpPlanningEngine(new JspritRouteSequenceOptimizer(),
            new RouteOptimizationProperties(300, 150, Duration.ofMinutes(5), 4711L, 50.0));

    private static TravelEstimate leg(double km) {
        return TravelEstimate.computed(BigDecimal.valueOf(km).setScale(3, RoundingMode.HALF_UP),
                Duration.ofMinutes(Math.round(km * 2)), "TEST", RoutingSource.PROVIDER,
                OffsetDateTime.parse("2026-12-01T06:00:00Z"));
    }

    private static VehicleCapacityReference truck(String code) {
        return new VehicleCapacityReference(SyntheticPlanningDay.id(code), code, code, null, null,
                SyntheticPlanningDay.id("type"), "T6", BigDecimal.valueOf(6000), BigDecimal.valueOf(30), 14, true,
                "AVAILABLE");
    }

    @Test
    @DisplayName("stops next to the second depot go on the truck that leaves from it, measured from there")
    void stopsNearTheSecondDepotGoOnItsTruck() {
        // Lurin at x 0, Callao at x 40; six customers around x 40.
        Map<UUID, Double> x = new LinkedHashMap<>();
        x.put(LURIN, 0.0);
        x.put(CALLAO, 40.0);
        List<PlannableOrder> orders = new ArrayList<>();
        for (int index = 0; index < 6; index++) {
            UUID customer = SyntheticPlanningDay.id("customer-" + index);
            x.put(customer, 38.0 + index);
            orders.add(new PlannableOrder(SyntheticPlanningDay.id("order-" + index), "TO-" + index, LURIN, customer,
                    null, null, SyntheticPlanningDay.DATE, "NORMAL", null, null, BigDecimal.valueOf(100),
                    BigDecimal.ONE, BigDecimal.ONE, null, null, OrderAmounts.NONE));
        }
        TravelMatrix.Builder travel = new TravelMatrix.Builder();
        x.forEach((from, a) -> x.forEach((to, b) -> travel.add(from, to, leg(Math.abs(a - b)))));

        VehicleCapacityReference atLurin = truck("LUR-1");
        VehicleCapacityReference atCallao = truck("CAL-1");
        PlanningInput input = new PlanningInput(LURIN, SyntheticPlanningDay.DATE, orders, List.of(atLurin, atCallao),
                List.of(), travel.build(), Map.of(), PlanningShift.DEFAULT, Map.of(), Map.of(atCallao.id(), CALLAO));

        PlanningProposal proposal = engine.plan(input);

        assertThat(proposal.unplanned()).isEmpty();
        assertThat(proposal.trips()).hasSize(1);
        assertThat(proposal.trips().get(0).vehicleId()).isEqualTo(atCallao.id());
        PlanningKpis kpis = ProposalMeter.measure(input, proposal.trips(), 0);
        // Driven from Callao: about 2 km to the first stop and 5 km along them - not 38 km from Lurin.
        assertThat(kpis.totalDistanceKm()).isLessThan(BigDecimal.TEN);
        assertThat(input.originOf(atLurin.id())).isEqualTo(LURIN);
        assertThat(input.originOf(atCallao.id())).isEqualTo(CALLAO);
    }
}
