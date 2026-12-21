package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.port.CodCollectionStorePort;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * An order delivered at a portal stop (V70): what was loaded for it on this trip - the ceiling a
 * partial delivery is measured against - and the result recorded for it, if any.
 *
 * @param delivery null while nothing has been recorded for this order at this stop
 * @param lines the order's products (V75), so a partial delivery can say which came back. Empty when
 *     only part of the order travels on this trip: its refusal is recorded in kilos
 */
@DeclaredNullability
public record PortalStopOrderView(UUID orderId, String orderNumber, @Nullable String customerName,
        BigDecimal assignedWeightKg, BigDecimal assignedVolumeM3, BigDecimal assignedPallets,
        @Nullable PortalDeliveryView delivery, List<PortalOrderLineView> lines,
        @Nullable PortalCashOnDeliveryView cashOnDelivery) {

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
    @DeclaredNullability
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
     * @param status derived, see {@link CollectionTaskViews#statusOf}
     */
    @DeclaredNullability
    public record PortalCollectionTaskView(UUID taskId, String customerName,
            CollectionTaskViews.DocumentType documentType, String documentNumber, String currency, BigDecimal amount,
            List<com.ebim.tms.shared.reference.CashPaymentMethod> acceptedMethods,
            @Nullable LocalDate dueDate, @Nullable String notes, BigDecimal collected, BigDecimal remaining,
            CollectionTaskViews.TaskStatus status,
            List<PortalCollectionView> collections) {
    }

    /** One recorded payment, as the driver sees it. */
    @DeclaredNullability
    public record PortalCollectionView(UUID id, CodViews.CollectionKind kind,
            com.ebim.tms.shared.reference.CashPaymentMethod method, BigDecimal amount, @Nullable String reference,
            java.time.OffsetDateTime collectedAt, boolean hasVoucher, CodViews.CollectionSource source) {

        static PortalCollectionView of(CodCollectionStorePort.CollectionRow row) {
            return new PortalCollectionView(row.id(), CodViews.CollectionKind.valueOf(row.kind()), row.method(),
                    row.amount(), row.reference(), row.collectedAt(), row.hasVoucher(),
                    CodViews.CollectionSource.valueOf(row.source()));
        }
    }

    /** One product of the order: how many were ordered, in what unit, and what one weighs. */
    @DeclaredNullability
    public record PortalOrderLineView(UUID orderLineId, int lineNumber, String materialCode,
            @Nullable String materialDescription, BigDecimal quantity, String uom,
            @Nullable BigDecimal unitWeightKg) {
    }
}
