package com.ebim.tms.planning.application;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * One trip's stop order now, against another order - the optimiser's proposal or the route
 * editor's draft (ADR-031). Writes nothing; {@code POST .../sequence-optimization/apply} does.
 *
 * @param tripVersion         send it back with the apply, so a trip changed in between is refused
 * @param applicable          whether the trip may still be resequenced (it has not left yet)
 * @param notApplicableReason why not, phrased for the planner, or null
 * @param algorithm           what produced {@link #proposed}: the optimiser's name, or {@code MANUAL}
 * @param provenance          {@code ROAD} when every leg came from a road router, {@code ESTIMATE}
 *                            when any came from the local geodesic estimator (ADR-010), {@code NONE}
 *                            when no leg could be measured at all
 * @param departureAt         when the run is assumed to start
 * @param departureAssumed    true when the trip has no planned departure and the default shift
 *                            start of its planning date was used instead - ETAs are then indicative
 * @param improved            false when the optimiser found nothing better than the current order,
 *                            in which case {@link #proposed} is the current order
 * @param unlocatedStops      stops whose destination has no coordinates; kept at the end, in their
 *                            current relative order, and never moved by the optimiser
 * @param lastChange          what the trip recorded the last time its order was chosen explicitly
 */
public record SequenceOptimizationView(
        UUID tripId,
        String shipmentNumber,
        long tripVersion,
        String tripStatus,
        boolean applicable,
        String notApplicableReason,
        String algorithm,
        String provenance,
        String provider,
        OffsetDateTime departureAt,
        boolean departureAssumed,
        Place origin,
        Plan current,
        Plan proposed,
        BigDecimal savingsKm,
        BigDecimal savingsPercent,
        long savingsMinutes,
        boolean improved,
        int unlocatedStops,
        LastChange lastChange) {

    /** A place on the map. Coordinates are null together when the master has none. */
    public record Place(UUID id, String code, String name, BigDecimal latitude, BigDecimal longitude) {
    }

    /**
     * One stop order, driven and scheduled.
     *
     * @param drivingMinutes   driving only
     * @param totalMinutes     departure to the end of service at the last scheduled stop - driving,
     *                         waiting for windows and service
     * @param windowViolations stops reached after their window closes
     * @param unscheduledStops stops with no ETA because a leg before them could not be measured
     */
    public record Plan(List<UUID> destinationIds, BigDecimal distanceKm, long drivingMinutes, long totalMinutes,
            int windowViolations, int unscheduledStops, List<Stop> stops) {

        public Plan {
            destinationIds = List.copyOf(destinationIds);
            stops = List.copyOf(stops);
        }
    }

    /**
     * One stop of a {@link Plan}. {@code legKm}/{@code legMinutes} are the leg that arrives here, null
     * when it could not be measured; the ETA fields are null from the first unmeasured leg on
     * (ADR-011 - a gap, never a guess).
     */
    public record Stop(int sequence, UUID destinationId, String code, String name, BigDecimal latitude,
            BigDecimal longitude, LocalTime windowStart, LocalTime windowEnd, BigDecimal legKm, Long legMinutes,
            OffsetDateTime etaArrivalAt, OffsetDateTime etaDepartureAt, long waitMinutes, boolean missesWindow) {
    }

    /** The trip's record of its last explicit resequencing (V78), or null when there has been none. */
    public record LastChange(String source, OffsetDateTime at, BigDecimal baselineKm, BigDecimal resultKm) {
    }
}
