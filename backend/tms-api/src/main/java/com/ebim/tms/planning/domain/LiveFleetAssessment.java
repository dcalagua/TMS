package com.ebim.tms.planning.domain;

import java.time.Duration;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;

/**
 * How a vehicle on the road stands, for the live fleet map (ADR-033). A pure function: the
 * service gathers the facts, this names them.
 *
 * <p><b>Informative, never a lifecycle.</b> Nothing here writes anything, and nothing downstream
 * may: "late" is a colour on a map and a word in a list, not a stop status, not an exception and
 * not a notification. ADR-007's rule holds unchanged - a position informs a person.
 *
 * <p>Three separate answers, because they fail separately:
 * <ul>
 *   <li>{@link Signal} - is the position fresh? A truck with no fix for 20 minutes may be on time
 *       or not; the map must not pretend to know;</li>
 *   <li>{@link ScheduleState} - against the next stop's service window, is the vehicle going to
 *       make it? Answered from the live estimate when there is a position, from the planned ETA
 *       (ADR-011) when there is not, and {@code UNKNOWN} when there is neither;</li>
 *   <li>{@link MarkerState} - the one colour the map draws, combining the two with a fixed
 *       precedence: {@code LATE} first (a vehicle past its window is late whether or not it is
 *       reporting), then {@code NO_SIGNAL}, then the schedule.</li>
 * </ul>
 */
public final class LiveFleetAssessment {

    private LiveFleetAssessment() {
    }

    public enum Signal {
        /** A position younger than the staleness threshold. */
        LIVE,
        /** A position, but older than the threshold. */
        STALE,
        /** No position at all for this trip. */
        NONE
    }

    public enum ScheduleState {
        ON_TIME,
        /** The estimate lands within the risk margin of the window's end, or the trip has an open incident. */
        AT_RISK,
        /** The estimate (or the arrival) is after the window's end, or the window has already closed. */
        LATE,
        /** No estimate: no position and no planned ETA, or a next stop without coordinates. */
        UNKNOWN
    }

    public enum MarkerState {
        ON_TIME,
        AT_RISK,
        LATE,
        NO_SIGNAL,
        UNKNOWN
    }

    public static Signal signal(OffsetDateTime lastPositionAt, OffsetDateTime now, Duration staleAfter) {
        if (lastPositionAt == null) {
            return Signal.NONE;
        }
        return lastPositionAt.isBefore(now.minus(staleAfter)) ? Signal.STALE : Signal.LIVE;
    }

    /**
     * @param expectedAt   when the vehicle is (or was) expected at its next stop - the arrival itself
     *                     when it is already there; null when nothing can say
     * @param atStop       the vehicle has arrived at its next stop and not left yet
     * @param windowEnd    the stop's window end, a wall-clock time in {@code zone}; null for no window
     */
    public static ScheduleState schedule(OffsetDateTime expectedAt, boolean atStop, LocalTime windowEnd, ZoneId zone,
            OffsetDateTime now, Duration riskMargin, int openIncidents) {
        if (expectedAt == null) {
            if (windowEnd != null && !atStop && now.isAfter(closing(now, zone, windowEnd))) {
                // No estimate, but the window shut and nobody has arrived: that much is known.
                return ScheduleState.LATE;
            }
            return ScheduleState.UNKNOWN;
        }
        if (windowEnd != null) {
            OffsetDateTime closes = closing(expectedAt, zone, windowEnd);
            if (expectedAt.isAfter(closes)) {
                return ScheduleState.LATE;
            }
            if (!atStop && now.isAfter(closes)) {
                return ScheduleState.LATE;
            }
            if (!atStop && expectedAt.isAfter(closes.minus(riskMargin))) {
                return ScheduleState.AT_RISK;
            }
        }
        return openIncidents > 0 ? ScheduleState.AT_RISK : ScheduleState.ON_TIME;
    }

    public static MarkerState marker(Signal signal, ScheduleState schedule) {
        if (schedule == ScheduleState.LATE) {
            return MarkerState.LATE;
        }
        if (signal != Signal.LIVE) {
            return MarkerState.NO_SIGNAL;
        }
        return switch (schedule) {
            case AT_RISK -> MarkerState.AT_RISK;
            case ON_TIME -> MarkerState.ON_TIME;
            default -> MarkerState.UNKNOWN;
        };
    }

    /** The window's end on the day of {@code reference}, in the stop's zone (StopScheduleEngine's rule). */
    static OffsetDateTime closing(OffsetDateTime reference, ZoneId zone, LocalTime windowEnd) {
        return reference.atZoneSameInstant(zone).toLocalDate().atTime(windowEnd).atZone(zone).toOffsetDateTime();
    }
}
