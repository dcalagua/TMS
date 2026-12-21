package com.ebim.tms.planning.application;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.settings.DriverStopReorderMode;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * What a new order of the pending stops would do, before it is saved (ADR-045): the same measuring the
 * office's en-route re-optimisation uses (ADR-037 - {@code RouteFrame}, {@code RoutingPort}, the ADR-011 ETA
 * engine), from where the vehicle is now. Writes nothing.
 *
 * @param deltaKm              after - before (negative is shorter)
 * @param deltaMinutes         after - before, total minutes to the end of the last pending stop
 * @param windowsNewlyAtRisk   stops that miss their window after and did not before
 * @param provenance           what the distances were measured with
 */
@DeclaredNullability
public record StopSequencePreviewView(
        UUID tripId,
        long tripVersion,
        DriverStopReorderMode mode,
        boolean requiresApproval,
        boolean changed,
        PortalRouteView.Start start,
        SequenceOptimizationView.Provenance provenance,
        Run before,
        Run after,
        BigDecimal deltaKm,
        long deltaMinutes,
        List<UUID> windowsNewlyAtRisk) {

    /** One order of the pending stops, measured. */
    @DeclaredNullability
    public record Run(List<UUID> stopIds, BigDecimal distanceKm, long drivingMinutes, long totalMinutes,
            int windowViolations, int unscheduledStops, List<RunStop> stops) {
    }

    /** One pending stop in that order. */
    @DeclaredNullability
    public record RunStop(UUID stopId, int sequence, @Nullable String locationName, @Nullable LocalTime windowStart,
            @Nullable LocalTime windowEnd, @Nullable BigDecimal legKm, @Nullable Long legMinutes,
            @Nullable OffsetDateTime etaArrivalAt, @Nullable OffsetDateTime etaDepartureAt, boolean missesWindow) {
    }
}
