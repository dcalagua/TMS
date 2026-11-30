package com.ebim.tms.planning.application;

import com.ebim.tms.shared.reference.GeoPoint;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * Where a vehicle is and from when it can drive on, for a replanning decision (ADR-037).
 *
 * <p>Read, in order: the stop it is standing at ({@link Source#AT_STOP}, leaving once its service
 * is done), its last reported position when that is fresh ({@link Source#LIVE_POSITION}), the last
 * stop it resolved ({@link Source#LAST_STOP}), the origin ({@link Source#ORIGIN}). A trip that has
 * not left yet starts at its origin at the planned departure ({@link Source#PLANNED_DEPARTURE}).
 *
 * <p>{@code moving} is true only for a reported position: legs from it are measured with
 * {@code RoutingPort.quickEstimate}, never cached and never sent to a vendor (ADR-033 section 4) -
 * caching a moving point would add a row per vehicle per decision.
 *
 * @param point              null when the vehicle cannot be placed at all; every leg from it is then
 *                           unknown and the schedule says so rather than inventing one
 * @param at                 when the vehicle can leave {@code point}
 * @param positionRecordedAt when the position was reported; null for every other source
 */
public record VehicleStart(Source source, GeoPoint point, BigDecimal latitude, BigDecimal longitude, String label,
        OffsetDateTime at, OffsetDateTime positionRecordedAt, boolean moving) {

    /** What the start was read from - shown to the planner, because it decides how much to trust an ETA. */
    public enum Source {
        AT_STOP,
        LIVE_POSITION,
        LAST_STOP,
        ORIGIN,
        PLANNED_DEPARTURE
    }
}
