package com.ebim.tms.planning.application;

import static com.ebim.tms.planning.application.DynamicPlanningFixtures.NINE;
import static com.ebim.tms.planning.application.DynamicPlanningFixtures.startAt;
import static com.ebim.tms.planning.application.DynamicPlanningFixtures.stop;
import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.planning.application.EnRoutePlanner.Proposal;
import com.ebim.tms.planning.application.EnRoutePlanner.StopState;
import com.ebim.tms.planning.application.optimization.VrpProblem;
import com.ebim.tms.planning.domain.StopExecutionStatus;
import com.ebim.tms.planning.infrastructure.JspritRouteSequenceOptimizer;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.ReportedPosition;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * ADR-037: re-optimising a trip on the road. Places on a line (kilometre {@code x}), one kilometre a
 * minute; the iteration bound ends every search, so the answers are the same on every machine.
 */
class EnRoutePlannerTest {

    private static final VrpProblem.Settings SETTINGS =
            new VrpProblem.Settings(400, 150, Duration.ofMinutes(5), 4711L, 50.0, true);

    private final JspritRouteSequenceOptimizer optimizer = new JspritRouteSequenceOptimizer();
    private final DynamicPlanningFixtures fx = new DynamicPlanningFixtures();

    @Test
    @DisplayName("completed and in-service stops stay in front; only pending stops are reordered, from the truck's position")
    void reordersOnlyPendingStopsFromThePosition() {
        UUID done = fx.place("Hecho", 10);
        UUID serving = fx.place("En servicio", 12);
        UUID far = fx.place("Lejos", 50);
        UUID near = fx.place("Cerca", 20);
        UUID middle = fx.place("Medio", 30);
        List<StopState> stops = List.of(
                stop(done, 1, StopExecutionStatus.COMPLETED),
                stop(serving, 2, StopExecutionStatus.IN_SERVICE),
                stop(far, 3, StopExecutionStatus.PENDING),
                stop(near, 4, StopExecutionStatus.PENDING),
                stop(middle, 5, StopExecutionStatus.PENDING));

        // The truck is at kilometre 15: the pending stops 50, 20, 30 cost 35 + 30 + 10 = 75 km as they are.
        Proposal proposal = EnRoutePlanner.propose(fx.frame(startAt(15, NINE)), stops, optimizer, SETTINGS);

        assertThat(proposal.fixed()).extracting(StopState::destinationId).containsExactly(done, serving);
        assertThat(proposal.currentPending()).containsExactly(far, near, middle);
        assertThat(proposal.current().distanceKm()).isEqualByComparingTo("75");
        assertThat(proposal.improved()).isTrue();
        assertThat(proposal.proposedPending()).containsExactly(near, middle, far);
        assertThat(proposal.proposed().distanceKm()).isEqualByComparingTo("35");
        // The pending stops are numbered after the fixed ones, and the first ETA counts from the position.
        assertThat(proposal.proposed().stops().getFirst().sequence()).isEqualTo(3);
        assertThat(proposal.proposed().stops().getFirst().etaArrivalAt()).isEqualTo(NINE.plusMinutes(5));
        assertThat(EnRoutePlanner.compose(stops, proposal.proposedPending()))
                .containsExactly(done, serving, near, middle, far);
    }

    @Test
    @DisplayName("windows of the pending stops are respected: a shorter tour that misses a window is not proposed")
    void respectsWindows() {
        UUID a = fx.place("A", 10);
        // B is further but closes at 09:30: it must come first even though A is on the way.
        UUID b = fx.place("B", 25, null, LocalTime.of(9, 30));
        UUID c = fx.place("C", 15);
        List<StopState> stops = List.of(
                stop(a, 1, StopExecutionStatus.PENDING),
                stop(c, 2, StopExecutionStatus.PENDING),
                stop(b, 3, StopExecutionStatus.PENDING));
        fx.service.put(a, 20);
        fx.service.put(c, 20);

        Proposal proposal = EnRoutePlanner.propose(fx.frame(startAt(0, NINE)), stops, optimizer, SETTINGS);

        // As it is: A at 09:10, C at 09:35, B at 10:05 - B's window is missed.
        assertThat(proposal.current().windowViolations()).isEqualTo(1);
        assertThat(proposal.improved()).isTrue();
        assertThat(proposal.proposed().windowViolations()).isZero();
        assertThat(proposal.proposedPending().getFirst()).isEqualTo(b);
    }

    @Test
    @DisplayName("nothing better found: the current order comes back unchanged")
    void neverWorseThanWhatIsThere() {
        UUID a = fx.place("A", 10);
        UUID b = fx.place("B", 20);
        UUID c = fx.place("C", 30);
        List<StopState> stops = List.of(stop(a, 1, StopExecutionStatus.PENDING),
                stop(b, 2, StopExecutionStatus.PENDING), stop(c, 3, StopExecutionStatus.PENDING));

        Proposal proposal = EnRoutePlanner.propose(fx.frame(startAt(0, NINE)), stops, optimizer, SETTINGS);

        assertThat(proposal.improved()).isFalse();
        assertThat(proposal.proposedPending()).containsExactly(a, b, c);
    }

    @Test
    @DisplayName("the start is the stop the truck is at (after its service), else a fresh position, else the last stop, else the origin")
    void startPrecedence() {
        UUID first = fx.place("Primera", 10);
        UUID second = fx.place("Segunda", 20);
        UUID third = fx.place("Tercera", 30);
        MasterReference origin = new MasterReference(UUID.randomUUID(), "CD", "CD", BigDecimal.ZERO,
                DynamicPlanningFixtures.longitude(0), null);
        Map<UUID, Integer> service = Map.of(second, 30);
        ReportedPosition fresh = new ReportedPosition(UUID.randomUUID(), NINE.minusMinutes(5), BigDecimal.ZERO,
                DynamicPlanningFixtures.longitude(14), null, null, "carrier-portal");
        ReportedPosition stale = new ReportedPosition(UUID.randomUUID(), NINE.minusHours(2), BigDecimal.ZERO,
                DynamicPlanningFixtures.longitude(14), null, null, "carrier-portal");
        Duration maxAge = Duration.ofMinutes(30);

        List<StopState> atSecond = List.of(stop(first, 1, StopExecutionStatus.COMPLETED),
                new StopState(UUID.randomUUID(), second, 2, StopExecutionStatus.ARRIVED, NINE.minusMinutes(10), null),
                stop(third, 3, StopExecutionStatus.PENDING));
        VehicleStart there = EnRoutePlanner.startOf(atSecond, fx.places, service, Optional.of(fresh), maxAge, origin,
                NINE.minusHours(1), NINE);
        assertThat(there.source()).isEqualTo(VehicleStart.Source.AT_STOP);
        assertThat(there.label()).isEqualTo("Segunda");
        assertThat(there.at()).isEqualTo(NINE.plusMinutes(20));

        List<StopState> between = List.of(stop(first, 1, StopExecutionStatus.COMPLETED),
                stop(second, 2, StopExecutionStatus.PENDING), stop(third, 3, StopExecutionStatus.PENDING));
        VehicleStart live = EnRoutePlanner.startOf(between, fx.places, service, Optional.of(fresh), maxAge, origin,
                NINE.minusHours(1), NINE);
        assertThat(live.source()).isEqualTo(VehicleStart.Source.LIVE_POSITION);
        assertThat(live.moving()).isTrue();
        assertThat(live.at()).isEqualTo(NINE);

        VehicleStart lastStop = EnRoutePlanner.startOf(between, fx.places, service, Optional.of(stale), maxAge,
                origin, NINE.minusHours(1), NINE);
        assertThat(lastStop.source()).isEqualTo(VehicleStart.Source.LAST_STOP);
        assertThat(lastStop.label()).isEqualTo("Primera");
        assertThat(lastStop.moving()).isFalse();

        List<StopState> untouched = List.of(stop(first, 1, StopExecutionStatus.PENDING));
        VehicleStart fromOrigin = EnRoutePlanner.startOf(untouched, fx.places, service, Optional.empty(), maxAge,
                origin, NINE.minusHours(1), NINE);
        assertThat(fromOrigin.source()).isEqualTo(VehicleStart.Source.ORIGIN);
        assertThat(fromOrigin.label()).isEqualTo("CD");
    }
}
