package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One trip's stop order now, against another order - the optimiser's proposal or the route
 * editor's draft (ADR-034). Writes nothing; {@code POST .../sequence-optimization/apply} does.
 *
 * @param tripVersion         send it back with the apply, so a trip changed in between is refused
 * @param applicable          whether the trip may still be resequenced (it has not left yet)
 * @param notApplicableReason why not, phrased for the planner, or null
 * @param algorithm           what produced {@link #proposed}: the optimiser's name, or {@code MANUAL}
 * @param provenance          what the distances were measured with
 * @param departureAt         when the run is assumed to start
 * @param departureAssumed    true when the trip has no planned departure and the default shift
 *                            start of its planning date was used instead - ETAs are then indicative
 * @param improved            false when the optimiser found nothing better than the current order,
 *                            in which case {@link #proposed} is the current order
 * @param unlocatedStops      stops whose destination has no coordinates; kept at the end, in their
 *                            current relative order, and never moved by the optimiser
 * @param lastChange          what the trip recorded the last time its order was chosen explicitly
 */
@DeclaredNullability
public record SequenceOptimizationView(
        UUID tripId,
        String shipmentNumber,
        long tripVersion,
        TripStatus tripStatus,
        boolean applicable,
        @Nullable String notApplicableReason,
        String algorithm,
        Provenance provenance,
        @Nullable String provider,
        OffsetDateTime departureAt,
        boolean departureAssumed,
        @Nullable Place origin,
        Plan current,
        Plan proposed,
        BigDecimal savingsKm,
        BigDecimal savingsPercent,
        long savingsMinutes,
        boolean improved,
        int unlocatedStops,
        @Nullable LastChange lastChange) {

    /** What the distances of a stop order were measured with (ADR-010). */
    public enum Provenance {
        /** Every leg came from a road router. */
        ROAD,
        /** Some leg came from the local geodesic estimator. */
        ESTIMATE,
        /** No leg could be measured at all. */
        NONE
    }

    /** Who chose the trip's current stop order ({@code ck_trip_sequence_source}, V78 and V97). */
    public enum ChangeSource {
        OPTIMIZED,
        MANUAL,
        /** The trip's driver, from the portal (ADR-045). */
        DRIVER;

        /** Who chose {@code trip}'s order, or null while the stops are still in assignment order. */
        static @Nullable ChangeSource of(Trip trip) {
            return trip.sequenceSource() == null ? null : valueOf(trip.sequenceSource());
        }
    }

    /**
     * A place on the map. Coordinates are null together when the master has none; the id is null when it is
     * where the vehicle is now rather than a location of the master (ADR-037).
     */
    @DeclaredNullability
    public record Place(@Nullable UUID id, @Nullable String code, @Nullable String name, @Nullable BigDecimal latitude,
            @Nullable BigDecimal longitude) {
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
    @DeclaredNullability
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
    @DeclaredNullability
    public record Stop(int sequence, UUID destinationId, @Nullable String code, @Nullable String name,
            @Nullable BigDecimal latitude, @Nullable BigDecimal longitude, @Nullable LocalTime windowStart,
            @Nullable LocalTime windowEnd, @Nullable BigDecimal legKm, @Nullable Long legMinutes,
            @Nullable OffsetDateTime etaArrivalAt, @Nullable OffsetDateTime etaDepartureAt, long waitMinutes,
            boolean missesWindow) {
    }

    /** The trip's record of its last explicit resequencing (V78), or null when there has been none. */
    @DeclaredNullability
    public record LastChange(ChangeSource source, OffsetDateTime at, BigDecimal baselineKm, BigDecimal resultKm) {

        /** What {@code trip} recorded, or null when nobody has resequenced it. */
        static LastChange of(Trip trip) {
            return trip.sequenceSource() == null ? null
                    : new LastChange(ChangeSource.of(trip), trip.sequenceChangedAt(),
                            trip.sequenceBaselineKm(), trip.sequenceResultKm());
        }
    }
}
