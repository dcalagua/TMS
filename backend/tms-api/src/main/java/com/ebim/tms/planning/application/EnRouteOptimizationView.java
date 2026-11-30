package com.ebim.tms.planning.application;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * A re-optimisation of a trip on the road (ADR-037): where the vehicle is, which stops are fixed, and
 * the pending stops as they are and as proposed.
 *
 * <p>{@code comparison} is ADR-034's single-trip view, unchanged in shape so the office screen reuses
 * the same comparison and map: its {@code origin} is the vehicle's start, its {@code departureAt} the
 * moment it can drive on, and its two plans hold the <em>pending</em> stops only, numbered with the
 * sequence they will have on the trip.
 *
 * @param pendingDestinationIds the pending stops in their current order: what {@code /apply} must be
 *                              given a permutation of
 * @param windowsAtRiskBefore   pending stops whose ETA misses their window in the current order
 * @param windowsAtRiskAfter    the same in the proposed order
 */
public record EnRouteOptimizationView(
        SequenceOptimizationView comparison,
        Start start,
        List<FixedStop> fixedStops,
        List<UUID> pendingDestinationIds,
        int windowsAtRiskBefore,
        int windowsAtRiskAfter) {

    /** Where the vehicle starts from, and what that was read from. */
    public record Start(String source, BigDecimal latitude, BigDecimal longitude, String label, OffsetDateTime at,
            OffsetDateTime positionRecordedAt) {

        static Start of(VehicleStart start) {
            return new Start(start.source().name(), start.latitude(), start.longitude(), start.label(), start.at(),
                    start.positionRecordedAt());
        }
    }

    /** A stop the re-optimisation leaves where it is: done, failed, skipped, or being served now. */
    public record FixedStop(int sequence, UUID destinationId, String code, String name, String executionStatus) {
    }
}
