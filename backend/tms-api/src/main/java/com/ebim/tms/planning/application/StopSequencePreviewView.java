package com.ebim.tms.planning.application;

import com.ebim.tms.shared.settings.DriverStopReorderMode;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * What a new order of the pending stops would do, before it is saved (ADR-045): the same measuring the
 * office's en-route re-optimisation uses (ADR-037 - {@code RouteFrame}, {@code RoutingPort}, the ADR-011 ETA
 * engine), from where the vehicle is now. Writes nothing.
 *
 * @param deltaKm              after - before (negative is shorter)
 * @param deltaMinutes         after - before, total minutes to the end of the last pending stop
 * @param windowsNewlyAtRisk   stops that miss their window after and did not before
 * @param provenance           {@code ROAD}, {@code ESTIMATE} (a straight-line leg was used) or {@code NONE}
 */
public record StopSequencePreviewView(
        UUID tripId,
        long tripVersion,
        DriverStopReorderMode mode,
        boolean requiresApproval,
        boolean changed,
        PortalRouteView.Start start,
        String provenance,
        Run before,
        Run after,
        BigDecimal deltaKm,
        long deltaMinutes,
        List<UUID> windowsNewlyAtRisk) {

    /** One order of the pending stops, measured. */
    public record Run(List<UUID> stopIds, BigDecimal distanceKm, long drivingMinutes, long totalMinutes,
            int windowViolations, int unscheduledStops, List<RunStop> stops) {
    }

    /** One pending stop in that order. */
    public record RunStop(UUID stopId, int sequence, String locationName, LocalTime windowStart, LocalTime windowEnd,
            BigDecimal legKm, Long legMinutes, OffsetDateTime etaArrivalAt, OffsetDateTime etaDepartureAt,
            boolean missesWindow) {
    }
}
