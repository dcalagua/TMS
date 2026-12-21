package com.ebim.tms.planning.application;

import static com.ebim.tms.planning.application.DynamicPlanningFixtures.NINE;
import static com.ebim.tms.planning.application.DynamicPlanningFixtures.startAt;
import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.planning.application.InsertionOptionsView.BlockedReason;
import com.ebim.tms.planning.application.UrgentInsertionPlanner.Insertion;
import com.ebim.tms.planning.application.UrgentInsertionPlanner.Rankable;
import com.ebim.tms.planning.domain.TripStatus;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** ADR-037: cheapest feasible insertion of an urgent order, and the ranking of today's trips. */
class UrgentInsertionPlannerTest {

    private final DynamicPlanningFixtures fx = new DynamicPlanningFixtures();

    @Test
    @DisplayName("the order goes where it adds the fewest kilometres: on the way costs nothing")
    void cheapestByKilometres() {
        UUID a = fx.place("A", 10);
        UUID b = fx.place("B", 30);
        UUID urgent = fx.place("Urgente", 20);

        Insertion insertion = UrgentInsertionPlanner.cheapest(fx.frame(startAt(0, NINE)), List.of(a, b), 0, urgent);

        assertThat(insertion.position()).isEqualTo(2);
        assertThat(insertion.addedKm()).isEqualByComparingTo("0");
        assertThat(insertion.joinsExistingStop()).isFalse();
        assertThat(insertion.after().destinationIds()).containsExactly(a, urgent, b);
        assertThat(insertion.newStop().etaArrivalAt()).isEqualTo(NINE.plusMinutes(20));
    }

    @Test
    @DisplayName("a window outranks kilometres: the urgent order goes first when that is the only way it is on time")
    void windowBeforeKilometres() {
        UUID a = fx.place("A", 10);
        UUID b = fx.place("B", 30);
        UUID urgent = fx.place("Urgente", 20, null, LocalTime.of(9, 25));
        fx.service.put(a, 30);

        Insertion insertion = UrgentInsertionPlanner.cheapest(fx.frame(startAt(0, NINE)), List.of(a, b), 0, urgent);

        assertThat(insertion.position()).isEqualTo(1);
        assertThat(insertion.newStop().missesWindow()).isFalse();
        assertThat(insertion.newViolations()).isZero();
        assertThat(insertion.addedKm()).isEqualByComparingTo("20");
    }

    @Test
    @DisplayName("on the road the order is placed after the stops already reached, numbered after them")
    void onTheRoadAfterTheFixedStops() {
        UUID c = fx.place("C", 40);
        UUID d = fx.place("D", 60);
        UUID urgent = fx.place("Urgente", 45);

        // Two stops behind the truck (fixed), the truck at kilometre 30, C and D still to go.
        Insertion insertion = UrgentInsertionPlanner.cheapest(fx.frame(startAt(30, NINE)), List.of(c, d), 2, urgent);

        assertThat(insertion.position()).isEqualTo(4);
        assertThat(insertion.newStop().sequence()).isEqualTo(4);
        assertThat(insertion.after().destinationIds()).containsExactly(c, urgent, d);
        assertThat(insertion.addedKm()).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("a trip that already stops at the destination takes the order with no detour")
    void joinsAnExistingStop() {
        UUID a = fx.place("A", 10);
        UUID b = fx.place("B", 30);

        Insertion insertion = UrgentInsertionPlanner.cheapest(fx.frame(startAt(0, NINE)), List.of(a, b), 0, b);

        assertThat(insertion.joinsExistingStop()).isTrue();
        assertThat(insertion.position()).isEqualTo(2);
        assertThat(insertion.addedKm()).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("a position chosen by hand is measured the same way")
    void chosenPosition() {
        UUID a = fx.place("A", 10);
        UUID b = fx.place("B", 30);
        UUID urgent = fx.place("Urgente", 20);

        Insertion last = UrgentInsertionPlanner.at(fx.frame(startAt(0, NINE)), List.of(a, b), 0, urgent, 3);

        assertThat(last.position()).isEqualTo(3);
        assertThat(last.addedKm()).isEqualByComparingTo("10");
    }

    @Test
    @DisplayName("ranking: feasible first, then windows at risk, kilometres, minutes, capacity left, truck distance")
    void ranking() {
        Rankable blocked = new Rankable(false, 0, new BigDecimal("1"), 1L, new BigDecimal("10"), BigDecimal.ONE);
        Rankable late = new Rankable(true, 1, new BigDecimal("2"), 5L, new BigDecimal("10"), BigDecimal.ONE);
        Rankable cheap = new Rankable(true, 0, new BigDecimal("3"), 9L, new BigDecimal("90"), BigDecimal.TEN);
        Rankable cheapRoomier = new Rankable(true, 0, new BigDecimal("3"), 9L, new BigDecimal("40"), BigDecimal.TEN);
        Rankable cheapCloser = new Rankable(true, 0, new BigDecimal("3"), 9L, new BigDecimal("40"), BigDecimal.ONE);
        Rankable unmeasured = new Rankable(true, 0, null, null, null, null);

        List<Rankable> options = new ArrayList<>(List.of(blocked, late, unmeasured, cheap, cheapRoomier, cheapCloser));
        options.sort(UrgentInsertionPlanner.RANKING);

        assertThat(options).containsExactly(cheapCloser, cheapRoomier, cheap, unmeasured, late, blocked);
    }

    @Test
    @DisplayName("policy: drafts and confirmed trips take it, a loaded truck does not, the road only with the goods on board")
    void policy() {
        assertThat(UrgentInsertionPolicy.refusal(TripStatus.DRAFT, false)).isNull();
        assertThat(UrgentInsertionPolicy.refusal(TripStatus.CONFIRMED, false)).isNull();
        assertThat(UrgentInsertionPolicy.refusal(TripStatus.READY_FOR_DISPATCH, true))
                .isEqualTo(BlockedReason.TRUCK_LOADED);
        assertThat(UrgentInsertionPolicy.refusal(TripStatus.IN_TRANSIT, false))
                .isEqualTo(BlockedReason.GOODS_NOT_ON_BOARD);
        assertThat(UrgentInsertionPolicy.refusal(TripStatus.IN_TRANSIT, true)).isNull();
        assertThat(UrgentInsertionPolicy.refusal(TripStatus.COMPLETED, true)).isEqualTo(BlockedReason.TRIP_CLOSED);
        assertThat(UrgentInsertionPolicy.requiresGoodsOnBoard(TripStatus.IN_TRANSIT)).isTrue();
        assertThat(UrgentInsertionPolicy.requiresGoodsOnBoard(TripStatus.CONFIRMED)).isFalse();
    }

    @Test
    @DisplayName("capacity use is reported on the binding dimension")
    void capacityUse() {
        CapacityLimits limits = new CapacityLimits(new BigDecimal("1000"), new BigDecimal("10"), new BigDecimal("10"));
        CapacityLoad load = new CapacityLoad(new BigDecimal("900"), new BigDecimal("2"), new BigDecimal("3"), 2);
        BindingDimension binding = limits.bindingDimension(load);
        assertThat(binding).isEqualTo(BindingDimension.WEIGHT);
        assertThat(UrgentInsertionService.usedPercent(limits, load, binding)).isEqualByComparingTo("90.0");
        CapacityLoad over = new CapacityLoad(new BigDecimal("1200"), new BigDecimal("2"), new BigDecimal("3"), 3);
        assertThat(limits.accommodates(over)).isFalse();
    }
}
