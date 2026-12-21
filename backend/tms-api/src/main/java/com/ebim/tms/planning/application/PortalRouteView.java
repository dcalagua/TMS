package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.port.StopSequenceProposalStorePort;
import com.ebim.tms.planning.domain.EtaSource;
import com.ebim.tms.planning.domain.StopExecutionStatus;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.settings.DriverStopReorderMode;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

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
 * @param provenance        what the measured legs came from
 * @param geometry          the street line through origin and stops, only when a road provider drew it;
 *                          null otherwise - draw straight lines and say so
 * @param sequenceSource    who chose the current order (V78); null while it is the assignment order
 * @param reorder           may this caller reorder now, and if not, why
 */
@DeclaredNullability
public record PortalRouteView(
        UUID tripId,
        String shipmentNumber,
        TripStatus status,
        PortalTripSummaryView.Phase phase,
        long tripVersion,
        @Nullable Point origin,
        List<RouteStop> stops,
        @Nullable Position position,
        @Nullable Start start,
        List<Leg> legs,
        BigDecimal distanceKm,
        SequenceOptimizationView.Provenance provenance,
        @Nullable Geometry geometry,
        SequenceOptimizationView.@Nullable ChangeSource sequenceSource,
        @Nullable OffsetDateTime sequenceChangedAt,
        Reorder reorder) {

    /** Whether an arrival estimate was measured now or is the one the office left stamped. */
    public enum EtaBasis {
        /** Now, from where the vehicle is. */
        LIVE,
        /** Stamped on the plan (ADR-011). */
        PLANNED
    }

    /** Why the caller may not reorder now. */
    public enum ReorderBlocker {
        /** The company does not let drivers reorder. */
        DISABLED,
        NOT_ON_ROAD,
        FEWER_THAN_TWO_PENDING
    }

    /** A named point. */
    @DeclaredNullability
    public record Point(String name, @Nullable BigDecimal latitude, @Nullable BigDecimal longitude) {
    }

    /**
     * One stop.
     *
     * @param plannedArrivalAt the arrival the office last stamped on the stop (ADR-011); null when none
     * @param eta              the best arrival estimate now: on the road, a pending stop's is measured live from
     *                         the vehicle ({@code basis = LIVE}); otherwise the stamped one ({@code PLANNED});
     *                         null when nothing could be estimated - a gap, never an invented time
     */
    @DeclaredNullability
    public record RouteStop(UUID stopId, int sequence, StopExecutionStatus status, boolean movable,
            @Nullable String locationCode, @Nullable String locationName, @Nullable String address,
            @Nullable BigDecimal latitude, @Nullable BigDecimal longitude, @Nullable LocalTime windowStart,
            @Nullable LocalTime windowEnd, @Nullable String contactName, @Nullable String contactPhone,
            @Nullable OffsetDateTime plannedArrivalAt, @Nullable Eta eta) {
    }

    /** An arrival estimate with its provenance: {@code MEASURED_ROUTE} or {@code FALLBACK} (a straight line). */
    @DeclaredNullability
    public record Eta(OffsetDateTime arrivalAt, OffsetDateTime departureAt, EtaSource source, boolean missesWindow,
            EtaBasis basis) {
    }

    /** The vehicle's last reported position. */
    @DeclaredNullability
    public record Position(BigDecimal latitude, BigDecimal longitude, OffsetDateTime recordedAt) {
    }

    /** Where the vehicle is taken to be for the live ETAs (ADR-037). */
    @DeclaredNullability
    public record Start(VehicleStart.Source source, @Nullable String label, @Nullable BigDecimal latitude,
            @Nullable BigDecimal longitude, OffsetDateTime at) {

        static Start of(VehicleStart vehicle) {
            return new Start(vehicle.source(), vehicle.label(), vehicle.latitude(), vehicle.longitude(), vehicle.at());
        }
    }

    /** One leg, {@code fromStopId} null for the origin; a leg nobody could measure has no figures and no provenance. */
    @DeclaredNullability
    public record Leg(@Nullable UUID fromStopId, UUID toStopId, @Nullable BigDecimal distanceKm,
            @Nullable Long travelMinutes, SequenceOptimizationView.@Nullable Provenance provenance) {
    }

    /** An encoded polyline ({@code encoding = "polyline6"}: Google's algorithm at 6 decimals) and who drew it. */
    @DeclaredNullability
    public record Geometry(String encoding, String polyline, String provider) {
    }

    /**
     * Whether the caller may reorder the pending stops now.
     *
     * @param blockers          why not; empty when {@code allowed}
     * @param requiresApproval  true in APPROVAL mode: saving sends a proposal to the office
     * @param proposal          the newest proposal of this trip (APPROVAL), whatever its status; null when none
     */
    @DeclaredNullability
    public record Reorder(DriverStopReorderMode mode, boolean allowed, List<ReorderBlocker> blockers,
            boolean requiresApproval, @Nullable Proposal proposal) {
    }

    /** A driver's proposal as the driver sees it; a rejected one carries the office's reason. */
    @DeclaredNullability
    public record Proposal(UUID id, StopSequenceProposalStorePort.Status status, List<UUID> stopIds,
            OffsetDateTime createdAt, @Nullable OffsetDateTime decidedAt, @Nullable String decisionReason) {
    }
}
