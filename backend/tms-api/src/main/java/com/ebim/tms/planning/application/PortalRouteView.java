package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.EtaSource;
import com.ebim.tms.planning.domain.StopExecutionStatus;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.shared.settings.DriverStopReorderMode;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * The driver's route on a map (ADR-045): {@code GET /portal/trips/{id}/route}. What the web portal and the
 * Android app draw - the same answer for both.
 *
 * @param tripVersion       the version a reorder must send back ({@code PUT .../stop-sequence})
 * @param origin            where the trip leaves from; null when the run has no origin
 * @param stops             in sequence; {@code movable} are the PENDING ones a reorder may move
 * @param position          the vehicle's last reported position; null when none was reported
 * @param start             where the live ETAs are measured from on the road (ADR-037's vehicle start);
 *                          null before departure
 * @param legs              origin -> first stop -> ... -> last stop, each from {@code RoutingPort} with its
 *                          provenance; a leg that could not be measured has null figures
 * @param distanceKm        the sum of the measured legs
 * @param provenance        {@code ROAD} (every measured leg from a road provider), {@code ESTIMATE} (any was
 *                          a straight-line estimate) or {@code NONE}
 * @param geometry          the street line through origin and stops, only when a road provider drew it;
 *                          null otherwise - draw straight lines and say so
 * @param sequenceSource    who chose the current order (V78): OPTIMIZED, MANUAL, DRIVER or null
 * @param reorder           may this caller reorder now, and if not, why
 */
public record PortalRouteView(
        UUID tripId,
        String shipmentNumber,
        TripStatus status,
        PortalTripSummaryView.Phase phase,
        long tripVersion,
        Point origin,
        List<RouteStop> stops,
        Position position,
        Start start,
        List<Leg> legs,
        BigDecimal distanceKm,
        String provenance,
        Geometry geometry,
        String sequenceSource,
        OffsetDateTime sequenceChangedAt,
        Reorder reorder) {

    /** A named point. */
    public record Point(String name, BigDecimal latitude, BigDecimal longitude) {
    }

    /**
     * One stop.
     *
     * @param plannedArrivalAt the arrival the office last stamped on the stop (ADR-011); null when none
     * @param eta              the best arrival estimate now: on the road, a pending stop's is measured live from
     *                         the vehicle ({@code basis = LIVE}); otherwise the stamped one ({@code PLANNED});
     *                         null when nothing could be estimated - a gap, never an invented time
     */
    public record RouteStop(UUID stopId, int sequence, StopExecutionStatus status, boolean movable,
            String locationCode, String locationName, String address, BigDecimal latitude, BigDecimal longitude,
            LocalTime windowStart, LocalTime windowEnd, String contactName, String contactPhone,
            OffsetDateTime plannedArrivalAt, Eta eta) {
    }

    /** An arrival estimate with its provenance: {@code MEASURED_ROUTE} or {@code FALLBACK} (a straight line). */
    public record Eta(OffsetDateTime arrivalAt, OffsetDateTime departureAt, EtaSource source, boolean missesWindow,
            String basis) {
    }

    /** The vehicle's last reported position. */
    public record Position(BigDecimal latitude, BigDecimal longitude, OffsetDateTime recordedAt) {
    }

    /** Where the vehicle is taken to be for the live ETAs (ADR-037): AT_STOP, LIVE_POSITION, LAST_STOP, ORIGIN. */
    public record Start(String source, String label, BigDecimal latitude, BigDecimal longitude, OffsetDateTime at) {
    }

    /** One leg, {@code fromStopId} null for the origin. */
    public record Leg(UUID fromStopId, UUID toStopId, BigDecimal distanceKm, Long travelMinutes, String provenance) {
    }

    /** An encoded polyline ({@code encoding = "polyline6"}: Google's algorithm at 6 decimals) and who drew it. */
    public record Geometry(String encoding, String polyline, String provider) {
    }

    /**
     * Whether the caller may reorder the pending stops now.
     *
     * @param blockers          why not: {@code DISABLED}, {@code NOT_ON_ROAD}, {@code FEWER_THAN_TWO_PENDING}
     * @param requiresApproval  true in APPROVAL mode: saving sends a proposal to the office
     * @param proposal          the newest proposal of this trip (APPROVAL), whatever its status; null when none
     */
    public record Reorder(DriverStopReorderMode mode, boolean allowed, List<String> blockers,
            boolean requiresApproval, Proposal proposal) {
    }

    /** A driver's proposal as the driver sees it: PENDING, APPROVED, REJECTED (with the reason) or SUPERSEDED. */
    public record Proposal(UUID id, String status, List<UUID> stopIds, OffsetDateTime createdAt,
            OffsetDateTime decidedAt, String decisionReason) {
    }
}
