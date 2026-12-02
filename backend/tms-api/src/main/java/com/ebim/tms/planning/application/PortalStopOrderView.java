package com.ebim.tms.planning.application;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * An order delivered at a portal stop (V70): what was loaded for it on this trip - the ceiling a
 * partial delivery is measured against - and the result recorded for it, if any.
 *
 * @param delivery null while nothing has been recorded for this order at this stop
 * @param lines the order's products (V75), so a partial delivery can say which came back. Empty when
 *     only part of the order travels on this trip: its refusal is recorded in kilos
 */
public record PortalStopOrderView(UUID orderId, String orderNumber, String customerName,
        BigDecimal assignedWeightKg, BigDecimal assignedVolumeM3, BigDecimal assignedPallets,
        PortalDeliveryView delivery, List<PortalOrderLineView> lines, PortalCashOnDeliveryView cashOnDelivery) {

    /** The order without cash-on-delivery terms. */
    public PortalStopOrderView(UUID orderId, String orderNumber, String customerName, BigDecimal assignedWeightKg,
            BigDecimal assignedVolumeM3, BigDecimal assignedPallets, PortalDeliveryView delivery,
            List<PortalOrderLineView> lines) {
        this(orderId, orderNumber, customerName, assignedWeightKg, assignedVolumeM3, assignedPallets, delivery, lines,
                null);
    }

    /**
     * What the driver collects at the door (V93, ADR-041): the order's terms and what is already recorded
     * for it. {@code remaining} is what is still to collect - the terms less everything covered, credit
     * included - and never below zero.
     */
    public record PortalCashOnDeliveryView(String currency, BigDecimal amount,
            List<com.ebim.tms.shared.reference.CashPaymentMethod> acceptedMethods, BigDecimal paid,
            BigDecimal onCredit, BigDecimal remaining, List<PortalCollectionView> collections,
            boolean collectOnFailedDelivery) {

        /**
         * @param collectOnFailedDelivery the company records a collection when the delivery FAILED too (V98,
         *     ADR-046): the app then offers «Cobrar» after a failed result
         */
        public PortalCashOnDeliveryView(String currency, BigDecimal amount,
                List<com.ebim.tms.shared.reference.CashPaymentMethod> acceptedMethods, BigDecimal paid,
                BigDecimal onCredit, BigDecimal remaining, List<PortalCollectionView> collections) {
            this(currency, amount, acceptedMethods, paid, onCredit, remaining, collections, false);
        }
    }

    /**
     * A collection task at the stop (V98, ADR-046): a debt the customer pays the driver without a delivery,
     * such as an earlier invoice. {@code collected} counts every trip (as the office sees it), so a second
     * attempt never asks for what was already paid; {@code collections} are the ones of this trip.
     *
     * @param status OPEN (nothing yet), PARTIAL, COLLECTED or CANCELLED
     */
    public record PortalCollectionTaskView(UUID taskId, String customerName, String documentType,
            String documentNumber, String currency, BigDecimal amount,
            List<com.ebim.tms.shared.reference.CashPaymentMethod> acceptedMethods, java.time.LocalDate dueDate,
            String notes, BigDecimal collected, BigDecimal remaining, String status,
            List<PortalCollectionView> collections) {
    }

    /** One recorded payment, as the driver sees it. */
    public record PortalCollectionView(UUID id, String kind,
            com.ebim.tms.shared.reference.CashPaymentMethod method, BigDecimal amount, String reference,
            java.time.OffsetDateTime collectedAt, boolean hasVoucher, String source) {
    }

    /** One product of the order: how many were ordered, in what unit, and what one weighs. */
    public record PortalOrderLineView(UUID orderLineId, int lineNumber, String materialCode,
            String materialDescription, BigDecimal quantity, String uom, BigDecimal unitWeightKg) {
    }
}
