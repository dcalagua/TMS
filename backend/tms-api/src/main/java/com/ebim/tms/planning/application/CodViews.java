package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.DeliveryResult;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.reference.CashPaymentMethod;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * What the «Cobranza en ruta» screen reads (V93, ADR-041 section 4). Amounts are per currency and never
 * converted. {@code difference} is always covered minus due: negative is a shortfall, zero is square.
 */
public final class CodViews {

    private CodViews() {
    }

    /** What a row of the ledger is ({@code ck_cod_collection_kind}, V93): a payment, or its signed correction. */
    public enum CollectionKind {
        COLLECTION,
        ADJUSTMENT
    }

    /** Who recorded it ({@code ck_cod_collection_source}, V93). */
    public enum CollectionSource {
        CARRIER_PORTAL,
        OFFICE
    }

    /** Where a hand-over is ({@code ck_cod_handover_status}, V93). */
    public enum HandoverStatus {
        /** Counted, waiting for somebody else to confirm it. */
        PENDING,
        CONFIRMED,
        REJECTED
    }

    /** The report over a range of operating days. */
    @DeclaredNullability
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
     * @param tasks collection tasks on the trip or collected on it (V98)
     * @param flaggedCollections payments of orders whose delivery is no longer handed over (V98, E15)
     * @param uncounted cash and cheques in no live count yet - after a confirmed count, what a supplementary
     *     hand-over must cover (V98, E11)
     */
    @DeclaredNullability
    public record TripRowView(UUID tripId, String shipmentNumber, LocalDate planningDate, TripStatus tripStatus,
            @Nullable UUID driverId, @Nullable String driverName, @Nullable UUID carrierId,
            @Nullable String carrierName, String currency, long ordersWithTerms, long ordersDue, BigDecimal due,
            BigDecimal pending, MethodsView collected, BigDecimal paid, BigDecimal credit, BigDecimal covered,
            BigDecimal difference, BigDecimal toHandIn, @Nullable HandoverSummaryView handover, long tasks,
            long flaggedCollections, BigDecimal uncounted) {
    }

    /** Net collected per method. */
    @DeclaredNullability
    public record MethodsView(BigDecimal cash, BigDecimal transfer, BigDecimal yapePlin, BigDecimal check,
            BigDecimal credit) {
    }

    /**
     * The live hand-over of a trip and currency, when there is one: the pending count if any, else the latest
     * confirmed one; {@code handedAmount} and {@code difference} sum every live count (V98).
     */
    @DeclaredNullability
    public record HandoverSummaryView(UUID id, HandoverStatus status, BigDecimal handedAmount, BigDecimal difference) {
    }

    /** One currency over the whole range. */
    @DeclaredNullability
    public record TotalView(String currency, long trips, BigDecimal due, BigDecimal pending, BigDecimal paid,
            BigDecimal credit, BigDecimal difference, BigDecimal toHandIn, BigDecimal handedConfirmed,
            long handoversPending, long tripsWithoutHandover, long tripsWithDifference, long flaggedCollections) {
    }

    /** One trip in detail: every order with terms or collections, and the hand-over per currency. */
    @DeclaredNullability
    public record TripDetailView(UUID tripId, String shipmentNumber, LocalDate planningDate, TripStatus tripStatus,
            @Nullable UUID driverId, @Nullable String driverName, @Nullable UUID carrierId,
            @Nullable String carrierName, List<OrderView> orders, List<HandInView> handIn, List<TaskLineView> tasks) {
    }

    /**
     * One order of the trip. {@code difference} is null until the order was handed over (or, V98, collected on a
     * failed delivery): covered on this trip minus {@code dueOnTrip}.
     *
     * @param dueOnTrip what this trip owes for the order, the order counted once across its trips (V98, E14)
     * @param flaggedCollections payments here whose delivery is no longer handed over (V98, E15)
     */
    @DeclaredNullability
    public record OrderView(UUID orderId, @Nullable String orderNumber, @Nullable String customerName,
            @Nullable String destinationName, @Nullable UUID stopId, @Nullable Integer stopSequence,
            @Nullable DeliveryResult deliveryResult, String currency, @Nullable BigDecimal expected,
            List<CashPaymentMethod> acceptedMethods, BigDecimal paid, BigDecimal credit,
            @Nullable BigDecimal difference, List<CollectionView> collections, @Nullable BigDecimal dueOnTrip,
            long flaggedCollections) {
    }

    /**
     * One recorded payment or correction.
     *
     * @param flagged an order's payment whose delivery on this trip is no longer DELIVERED or PARTIAL (and not a
     *     FAILED one the company allows collecting on): review it (V98, E15)
     * @param collectionTaskId set for a collection task's payment (V98)
     */
    @DeclaredNullability
    public record CollectionView(UUID id, CollectionKind kind, CashPaymentMethod method, String currency,
            BigDecimal amount, @Nullable String reference, @Nullable String notes, @Nullable String reason,
            OffsetDateTime collectedAt, CollectionSource source, boolean hasVoucher, boolean flagged,
            @Nullable UUID collectionTaskId) {
    }

    /**
     * A collection task on the trip, or collected on it (V98, ADR-046).
     *
     * @param assignedHere the task is (still) assigned to this trip
     * @param status derived, see {@link CollectionTaskViews#statusOf}
     */
    @DeclaredNullability
    public record TaskLineView(UUID taskId, String customerName,
            CollectionTaskViews.DocumentType documentType, String documentNumber,
            @Nullable String destinationName, @Nullable UUID stopId, @Nullable Integer stopSequence, String currency,
            BigDecimal amount, BigDecimal collectedHere, BigDecimal collectedElsewhere, BigDecimal remaining,
            CollectionTaskViews.TaskStatus status,
            boolean assignedHere, List<CollectionView> collections) {
    }

    /**
     * The cash side of a trip in one currency: what the collections say the driver holds now, the live
     * hand-over (the pending count, else the latest confirmed one), the rejected counts, and since V98 every
     * confirmed count with what is still in none of them.
     *
     * @param counted the expected figure of every live count
     * @param uncounted {@code expectedNow - counted}, never below zero: what a supplementary hand-over covers
     */
    @DeclaredNullability
    public record HandInView(String currency, BigDecimal expectedNow, @Nullable HandoverView live,
            List<HandoverView> history, BigDecimal counted, BigDecimal uncounted, List<HandoverView> confirmed) {
    }

    /**
     * A hand-over. {@code recordedByMe} lets the screen say "somebody else must confirm" before the server
     * refuses it; the server refuses it anyway.
     */
    @DeclaredNullability
    public record HandoverView(UUID id, String currency, BigDecimal expectedAmount, BigDecimal handedAmount,
            BigDecimal difference, HandoverStatus status, @Nullable String notes, OffsetDateTime recordedAt,
            boolean recordedByMe, @Nullable OffsetDateTime confirmedAt, @Nullable OffsetDateTime rejectedAt,
            @Nullable String rejectionReason, long version, int supplementNumber) {
    }
}
