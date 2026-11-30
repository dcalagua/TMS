package com.ebim.tms.planning.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.ebim.tms.planning.domain.SimulatedRoute.Fix;
import com.ebim.tms.planning.domain.SimulatedRoute.Waypoint;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SimulatedRouteTest {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-01T10:00:00-05:00");

    // Roughly 10 km apart, due south.
    private static final double ORIGIN_LAT = -12.000;
    private static final double STOP_LAT = -12.090;
    private static final double LON = -77.000;

    @Test
    @DisplayName("drives from the origin towards the next stop at the given speed")
    void drivesTowardsTheNextStop() {
        List<Waypoint> route = List.of(
                new Waypoint(ORIGIN_LAT, LON, true, false, NOW.minusMinutes(6)),
                new Waypoint(STOP_LAT, LON, false, false, null));

        Fix fix = SimulatedRoute.positionAt(route, NOW, 50).orElseThrow();

        // 6 minutes at 50 km/h = 5 km of a ~10 km leg: about halfway.
        assertThat(fix.latitude().doubleValue()).isCloseTo(-12.045, within(0.003));
        assertThat(fix.longitude().doubleValue()).isCloseTo(LON, within(0.0001));
        assertThat(fix.headingDegrees().doubleValue()).isCloseTo(180, within(0.5));
        assertThat(fix.speedKph().doubleValue()).isEqualTo(50);
    }

    @Test
    @DisplayName("waits just short of a stop nobody has marked arrived: a position never arrives (ADR-007)")
    void waitsShortOfTheStop() {
        List<Waypoint> route = List.of(
                new Waypoint(ORIGIN_LAT, LON, true, false, NOW.minusHours(3)),
                new Waypoint(STOP_LAT, LON, false, false, null));

        Fix fix = SimulatedRoute.positionAt(route, NOW, 50).orElseThrow();

        assertThat(fix.latitude().doubleValue()).isGreaterThan(STOP_LAT).isLessThan(ORIGIN_LAT);
        assertThat(fix.speedKph().signum()).isZero();
    }

    @Test
    @DisplayName("stands on a stop marked arrived, then drives on from the last one left")
    void standsOnArrivedStopAndDrivesOn() {
        Waypoint origin = new Waypoint(ORIGIN_LAT, LON, true, false, NOW.minusHours(2));
        Fix atStop = SimulatedRoute.positionAt(List.of(origin, new Waypoint(STOP_LAT, LON, false, true, null)),
                NOW, 50).orElseThrow();
        assertThat(atStop.latitude().doubleValue()).isEqualTo(STOP_LAT);

        Fix next = SimulatedRoute.positionAt(List.of(origin,
                new Waypoint(STOP_LAT, LON, true, false, NOW),
                new Waypoint(-12.180, LON, false, false, null)), NOW, 50).orElseThrow();
        assertThat(next.latitude().doubleValue()).isEqualTo(STOP_LAT);
    }

    @Test
    @DisplayName("nothing to place: no route, or no origin before the first stop")
    void nothingToPlace() {
        assertThat(SimulatedRoute.positionAt(List.of(), NOW, 50)).isEmpty();
        assertThat(SimulatedRoute.positionAt(List.of(new Waypoint(STOP_LAT, LON, false, false, null)), NOW, 50))
                .isEmpty();
    }

    @Test
    @DisplayName("every stop resolved: parked at the last one")
    void parkedAtTheEnd() {
        Fix fix = SimulatedRoute.positionAt(List.of(
                new Waypoint(ORIGIN_LAT, LON, true, false, NOW.minusHours(2)),
                new Waypoint(STOP_LAT, LON, true, false, NOW.minusHours(1))), NOW, 50).orElseThrow();
        assertThat(fix.latitude().doubleValue()).isEqualTo(STOP_LAT);
        assertThat(fix.speedKph().signum()).isZero();
    }
}
