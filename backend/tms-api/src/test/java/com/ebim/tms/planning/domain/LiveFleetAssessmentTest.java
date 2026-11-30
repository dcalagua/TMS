package com.ebim.tms.planning.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.planning.domain.LiveFleetAssessment.MarkerState;
import com.ebim.tms.planning.domain.LiveFleetAssessment.ScheduleState;
import com.ebim.tms.planning.domain.LiveFleetAssessment.Signal;
import java.time.Duration;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class LiveFleetAssessmentTest {

    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    /** 10:00 in Lima. */
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-01T10:00:00-05:00");
    private static final Duration STALE = Duration.ofMinutes(10);
    private static final Duration MARGIN = Duration.ofMinutes(15);

    @Test
    @DisplayName("signal: none without a position, stale past the threshold, live otherwise")
    void signal() {
        assertThat(LiveFleetAssessment.signal(null, NOW, STALE)).isEqualTo(Signal.NONE);
        assertThat(LiveFleetAssessment.signal(NOW.minusMinutes(11), NOW, STALE)).isEqualTo(Signal.STALE);
        assertThat(LiveFleetAssessment.signal(NOW.minusMinutes(9), NOW, STALE)).isEqualTo(Signal.LIVE);
    }

    @Test
    @DisplayName("schedule against the window: on time, at risk inside the margin, late past the end")
    void scheduleAgainstTheWindow() {
        LocalTime end = LocalTime.of(11, 0);
        assertThat(schedule(NOW.plusMinutes(20), false, end, 0)).isEqualTo(ScheduleState.ON_TIME);
        assertThat(schedule(NOW.plusMinutes(50), false, end, 0)).isEqualTo(ScheduleState.AT_RISK);
        assertThat(schedule(NOW.plusMinutes(70), false, end, 0)).isEqualTo(ScheduleState.LATE);
    }

    @Test
    @DisplayName("a window that already closed with nobody there is late, even without an estimate")
    void closedWindowIsLate() {
        LocalTime end = LocalTime.of(9, 30);
        assertThat(schedule(null, false, end, 0)).isEqualTo(ScheduleState.LATE);
        assertThat(schedule(null, false, LocalTime.of(12, 0), 0)).isEqualTo(ScheduleState.UNKNOWN);
        assertThat(schedule(null, false, null, 0)).isEqualTo(ScheduleState.UNKNOWN);
    }

    @Test
    @DisplayName("at the stop: judged by the arrival, not by the clock")
    void atTheStop() {
        LocalTime end = LocalTime.of(9, 30);
        assertThat(schedule(NOW.minusMinutes(40), true, end, 0)).isEqualTo(ScheduleState.ON_TIME);
        assertThat(schedule(NOW.minusMinutes(20), true, end, 0)).isEqualTo(ScheduleState.LATE);
    }

    @Test
    @DisplayName("an open incident puts an otherwise on-time trip at risk; no window and no incident is on time")
    void incidents() {
        assertThat(schedule(NOW.plusMinutes(20), false, null, 1)).isEqualTo(ScheduleState.AT_RISK);
        assertThat(schedule(NOW.plusMinutes(20), false, null, 0)).isEqualTo(ScheduleState.ON_TIME);
    }

    @Test
    @DisplayName("marker precedence: late, then no signal, then the schedule")
    void markerPrecedence() {
        assertThat(LiveFleetAssessment.marker(Signal.NONE, ScheduleState.LATE)).isEqualTo(MarkerState.LATE);
        assertThat(LiveFleetAssessment.marker(Signal.STALE, ScheduleState.ON_TIME)).isEqualTo(MarkerState.NO_SIGNAL);
        assertThat(LiveFleetAssessment.marker(Signal.LIVE, ScheduleState.AT_RISK)).isEqualTo(MarkerState.AT_RISK);
        assertThat(LiveFleetAssessment.marker(Signal.LIVE, ScheduleState.ON_TIME)).isEqualTo(MarkerState.ON_TIME);
        assertThat(LiveFleetAssessment.marker(Signal.LIVE, ScheduleState.UNKNOWN)).isEqualTo(MarkerState.UNKNOWN);
    }

    private static ScheduleState schedule(OffsetDateTime expected, boolean atStop, LocalTime end, int incidents) {
        return LiveFleetAssessment.schedule(expected, atStop, end, LIMA, NOW, MARGIN, incidents);
    }
}
