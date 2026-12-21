package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.SequenceOptimizationView.Place;
import com.ebim.tms.planning.application.SequenceOptimizationView.Plan;
import com.ebim.tms.planning.application.SequenceOptimizationView.Provenance;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * «Insertar como urgente» (ADR-037): today's trips an order could join, cheapest first.
 *
 * @param eligible          false when the order itself cannot be inserted today (not released, not
 *                          for today, already on a trip); {@code options} is then empty and
 *                          {@code notEligibleReason} says why
 * @param tripsConsidered   today's trips from the order's origin that were looked at
 * @param tripsMeasured     how many of them were measured in detail - the closest
 *                          {@code tms.planning.dynamic.max-candidate-trips}
 */
@DeclaredNullability
public record InsertionOptionsView(
        UUID orderId,
        String orderNumber,
        @Nullable String customerName,
        String priority,
        LocalDate serviceDate,
        @Nullable Place destination,
        @Nullable LocalTime windowStart,
        @Nullable LocalTime windowEnd,
        BigDecimal weightKg,
        BigDecimal volumeM3,
        BigDecimal pallets,
        boolean eligible,
        @Nullable NotEligibleReason notEligibleReason,
        int tripsConsidered,
        int tripsMeasured,
        List<Option> options) {

    /** Why the order itself cannot be inserted into any of today's trips. */
    public enum NotEligibleReason {
        NOT_RELEASED,
        NOT_TODAY,
        ALREADY_PLANNED
    }

    /** Why one trip cannot take the order. */
    public enum BlockedReason {
        /** Loaded and ready for dispatch: the warehouse contract cannot reopen a closed load. */
        TRUCK_LOADED,
        /** On the road without the order's goods. */
        GOODS_NOT_ON_BOARD,
        /** Completed or cancelled. */
        TRIP_CLOSED,
        /** A draft whose planning run is no longer a draft. */
        RUN_CLOSED,
        /** The vehicle has already been at the order's destination. */
        DESTINATION_ALREADY_SERVED,
        UNIT_TOO_TALL,
        CAPACITY
    }

    /**
     * One trip and what taking the order would cost it.
     *
     * @param feasible               the trip can take the order now; when false, {@code blockedReason}
     *                               says why not
     * @param requiresGoodsOnBoard   the trip is on the road: it can take the order only if the office
     *                               confirms the goods are already on the vehicle
     * @param position               1-based place of the order's stop in the trip's sequence
     * @param insertAfter            the name of the stop the order would follow, null when it goes first
     * @param joinsExistingStop      the trip already stops at the order's destination
     * @param addedKm                kilometres the remaining route grows by; null when nothing measured
     * @param addedMinutes           minutes the remaining route grows by (driving, waiting and service)
     * @param newEtaArrivalAt        when the vehicle would reach the order's destination
     * @param windowsAtRiskBefore    stops of the remaining route that already miss their window
     * @param windowsAtRiskAfter     the same with the order inserted, the order's own stop included
     * @param capacityUsedPercentAfter the binding dimension's use after the insertion (ADR-022 geometry)
     * @param truckDistanceKm        straight-line kilometres from where the vehicle is now to the
     *                               order's destination
     */
    @DeclaredNullability
    public record Option(
            int rank,
            UUID tripId,
            String shipmentNumber,
            TripStatus tripStatus,
            long tripVersion,
            @Nullable String vehiclePlate,
            @Nullable String carrierName,
            boolean onRoad,
            boolean feasible,
            @Nullable BlockedReason blockedReason,
            boolean requiresGoodsOnBoard,
            int position,
            @Nullable String insertAfter,
            boolean joinsExistingStop,
            @Nullable BigDecimal addedKm,
            @Nullable Long addedMinutes,
            @Nullable OffsetDateTime newEtaArrivalAt,
            boolean newStopMissesWindow,
            int windowsAtRiskBefore,
            int windowsAtRiskAfter,
            @Nullable BindingDimension capacityBinding,
            @Nullable BigDecimal capacityUsedPercentAfter,
            @Nullable BigDecimal truckDistanceKm,
            EnRouteOptimizationView.Start truck,
            Provenance provenance,
            Plan before,
            Plan after) {
    }
}
