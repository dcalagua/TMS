package com.ebim.tms.planning.application;

import com.ebim.tms.shared.reference.CashPaymentMethod;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * What the «Cobranza en ruta» screen reads (V93, ADR-041 section 4). Amounts are per currency and never
 * converted. {@code difference} is always covered minus due: negative is a shortfall, zero is square.
 */
public final class CodViews {

    private CodViews() {
    }

    /** The report over a range of operating days. */
    public record ReportView(LocalDate from, LocalDate to, List<TripRowView> trips, List<TotalView> totals) {
    }

    /**
     * One trip and currency.
     *
     * @param due the terms of the orders handed over (DELIVERED or PARTIAL)
     * @param pending the terms of the orders with no result yet
     * @param paid money collected, every method but CREDIT
     * @param covered paid plus credit
     * @param difference covered minus due
     * @param toHandIn cash and cheques: what the driver must hand in
     */
    public record TripRowView(UUID tripId, String shipmentNumber, LocalDate planningDate, String tripStatus,
            UUID driverId, String driverName, UUID carrierId, String carrierName, String currency,
            long ordersWithTerms, long ordersDue, BigDecimal due, BigDecimal pending, MethodsView collected,
            BigDecimal paid, BigDecimal credit, BigDecimal covered, BigDecimal difference, BigDecimal toHandIn,
            HandoverSummaryView handover) {
    }

    /** Net collected per method. */
    public record MethodsView(BigDecimal cash, BigDecimal transfer, BigDecimal yapePlin, BigDecimal check,
            BigDecimal credit) {
    }

    /** The live hand-over of a trip and currency, when there is one. */
    public record HandoverSummaryView(UUID id, String status, BigDecimal handedAmount, BigDecimal difference) {
    }

    /** One currency over the whole range. */
    public record TotalView(String currency, long trips, BigDecimal due, BigDecimal pending, BigDecimal paid,
            BigDecimal credit, BigDecimal difference, BigDecimal toHandIn, BigDecimal handedConfirmed,
            long handoversPending, long tripsWithoutHandover, long tripsWithDifference) {
    }

    /** One trip in detail: every order with terms or collections, and the hand-over per currency. */
    public record TripDetailView(UUID tripId, String shipmentNumber, LocalDate planningDate, String tripStatus,
            UUID driverId, String driverName, UUID carrierId, String carrierName, List<OrderView> orders,
            List<HandInView> handIn) {
    }

    /** One order of the trip. {@code difference} is null until the order was handed over. */
    public record OrderView(UUID orderId, String orderNumber, String customerName, String destinationName,
            UUID stopId, Integer stopSequence, String deliveryResult, String currency, BigDecimal expected,
            List<CashPaymentMethod> acceptedMethods, BigDecimal paid, BigDecimal credit, BigDecimal difference,
            List<CollectionView> collections) {
    }

    /** One recorded payment or correction. */
    public record CollectionView(UUID id, String kind, CashPaymentMethod method, String currency, BigDecimal amount,
            String reference, String notes, String reason, OffsetDateTime collectedAt, String source,
            boolean hasVoucher) {
    }

    /**
     * The cash side of a trip in one currency: what the collections say the driver holds now, the live
     * hand-over, and the history of rejected counts.
     */
    public record HandInView(String currency, BigDecimal expectedNow, HandoverView live, List<HandoverView> history) {
    }

    /**
     * A hand-over. {@code recordedByMe} lets the screen say "somebody else must confirm" before the server
     * refuses it; the server refuses it anyway.
     */
    public record HandoverView(UUID id, String currency, BigDecimal expectedAmount, BigDecimal handedAmount,
            BigDecimal difference, String status, String notes, OffsetDateTime recordedAt, boolean recordedByMe,
            OffsetDateTime confirmedAt, OffsetDateTime rejectedAt, String rejectionReason, long version) {
    }
}
