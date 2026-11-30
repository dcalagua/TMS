package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.SequenceOptimizationView.Place;
import com.ebim.tms.planning.application.SequenceOptimizationView.Plan;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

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
public record InsertionOptionsView(
        UUID orderId,
        String orderNumber,
        String customerName,
        String priority,
        LocalDate serviceDate,
        Place destination,
        LocalTime windowStart,
        LocalTime windowEnd,
        BigDecimal weightKg,
        BigDecimal volumeM3,
        BigDecimal pallets,
        boolean eligible,
        String notEligibleReason,
        int tripsConsidered,
        int tripsMeasured,
        List<Option> options) {

    /**
     * One trip and what taking the order would cost it.
     *
     * @param feasible               the trip can take the order now; when false, {@code blockedReason}
     *                               is {@code CAPACITY}, {@code UNIT_TOO_TALL}, {@code TRUCK_LOADED},
     *                               {@code DESTINATION_ALREADY_SERVED} or {@code RUN_CLOSED}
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
    public record Option(
            int rank,
            UUID tripId,
            String shipmentNumber,
            String tripStatus,
            long tripVersion,
            String vehiclePlate,
            String carrierName,
            boolean onRoad,
            boolean feasible,
            String blockedReason,
            boolean requiresGoodsOnBoard,
            int position,
            String insertAfter,
            boolean joinsExistingStop,
            BigDecimal addedKm,
            Long addedMinutes,
            OffsetDateTime newEtaArrivalAt,
            boolean newStopMissesWindow,
            int windowsAtRiskBefore,
            int windowsAtRiskAfter,
            String capacityBinding,
            BigDecimal capacityUsedPercentAfter,
            BigDecimal truckDistanceKm,
            EnRouteOptimizationView.Start truck,
            String provenance,
            Plan before,
            Plan after) {
    }
}
