package com.ebim.tms.planning.application.port;

import com.ebim.tms.shared.reference.CashPaymentMethod;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Where cash-on-delivery collections and hand-overs are kept ({@code tms.cod_collection}, {@code tms.cod_handover};
 * ADR-041, ADR-046). Implemented in {@code infrastructure} over JDBC.
 */
public interface CodCollectionStorePort {

    /**
     * One collection row as stored. Exactly one of {@code orderId} and {@code collectionTaskId} is set
     * (V98, ADR-046): a payment for an order on delivery, or for a collection task.
     */
    record CollectionRow(UUID id, UUID tripId, UUID tripStopId, UUID orderId, String kind,
            CashPaymentMethod method, String currency, BigDecimal amount, String reference, String notes,
            String reason, OffsetDateTime collectedAt, String source, UUID recordedBy, String voucherStorageKey,
            String voucherContentType, Long voucherSizeBytes, OffsetDateTime createdAt, UUID collectionTaskId) {

        /** An order's payment (the V93 shape). */
        public CollectionRow(UUID id, UUID tripId, UUID tripStopId, UUID orderId, String kind,
                CashPaymentMethod method, String currency, BigDecimal amount, String reference, String notes,
                String reason, OffsetDateTime collectedAt, String source, UUID recordedBy, String voucherStorageKey,
                String voucherContentType, Long voucherSizeBytes, OffsetDateTime createdAt) {
            this(id, tripId, tripStopId, orderId, kind, method, currency, amount, reference, notes, reason, collectedAt,
                    source, recordedBy, voucherStorageKey, voucherContentType, voucherSizeBytes, createdAt, null);
        }

        public boolean hasVoucher() {
            return voucherStorageKey != null;
        }

        public boolean isTask() {
            return collectionTaskId != null;
        }
    }

    /** What a new row carries; the id and the creation instant are the database's. */
    record NewCollection(UUID companyId, UUID tripId, UUID tripStopId, UUID orderId, String kind,
            CashPaymentMethod method, String currency, BigDecimal amount, String reference, String notes,
            String reason, OffsetDateTime collectedAt, String source, UUID recordedBy, String voucherStorageKey,
            String voucherContentType, Long voucherSizeBytes, String voucherChecksum, UUID collectionTaskId) {

        /** An order's payment (the V93 shape). */
        public NewCollection(UUID companyId, UUID tripId, UUID tripStopId, UUID orderId, String kind,
                CashPaymentMethod method, String currency, BigDecimal amount, String reference, String notes,
                String reason, OffsetDateTime collectedAt, String source, UUID recordedBy, String voucherStorageKey,
                String voucherContentType, Long voucherSizeBytes, String voucherChecksum) {
            this(companyId, tripId, tripStopId, orderId, kind, method, currency, amount, reference, notes, reason,
                    collectedAt, source, recordedBy, voucherStorageKey, voucherContentType, voucherSizeBytes,
                    voucherChecksum, null);
        }
    }

    /**
     * One hand-over as stored. {@code supplementNumber} (V98, E11) is 0 for the first count of the trip
     * and currency, n for the n-th supplementary count of what was collected after it.
     */
    record HandoverRow(UUID id, UUID tripId, UUID driverId, String currency, BigDecimal expectedAmount,
            BigDecimal handedAmount, BigDecimal difference, String status, String notes, UUID recordedBy,
            OffsetDateTime recordedAt, UUID confirmedBy, OffsetDateTime confirmedAt, UUID rejectedBy,
            OffsetDateTime rejectedAt, String rejectionReason, long version, int supplementNumber) {

        /** A first count (the V93 shape). */
        public HandoverRow(UUID id, UUID tripId, UUID driverId, String currency, BigDecimal expectedAmount,
                BigDecimal handedAmount, BigDecimal difference, String status, String notes, UUID recordedBy,
                OffsetDateTime recordedAt, UUID confirmedBy, OffsetDateTime confirmedAt, UUID rejectedBy,
                OffsetDateTime rejectedAt, String rejectionReason, long version) {
            this(id, tripId, driverId, currency, expectedAmount, handedAmount, difference, status, notes, recordedBy,
                    recordedAt, confirmedBy, confirmedAt, rejectedBy, rejectedAt, rejectionReason, version, 0);
        }
    }

    /**
     * One trip and currency of the «Cobranza en ruta» report.
     *
     * @param due what the trip owes for its orders (counted once per order, {@link #ORDER_LINES}) plus what it
     *     collected for tasks
     * @param pending orders with no result yet on their latest trip, and open tasks assigned to the trip
     * @param paid the net collected in money, by every method but CREDIT
     * @param handedIn the net of CASH and CHECK: what the driver must hand in
     * @param counted the expected figure of every live count (V98, E11): what is already in a hand-over
     * @param flagged collections of orders whose delivery is no longer handed over (E15)
     */
    record TripRow(UUID tripId, String shipmentNumber, LocalDate planningDate, String tripStatus,
            UUID driverId, UUID carrierId, String currency, long ordersWithTerms, long ordersDue, BigDecimal due,
            BigDecimal pending, BigDecimal cash, BigDecimal transfer, BigDecimal wallet, BigDecimal cheque,
            BigDecimal credit, BigDecimal paid, BigDecimal handedIn, UUID handoverId, String handoverStatus,
            BigDecimal handedAmount, BigDecimal handoverDifference, long tasks, long flagged, BigDecimal counted) {

        /** Cash and cheques not in any live count yet. */
        public BigDecimal uncounted() {
            return handedIn.subtract(counted).max(BigDecimal.ZERO);
        }
    }

    /**
     * One order of the export (or of a trip's detail): its terms and what was collected for it on one trip,
     * by method. Orders with terms on a trip of the range, plus orders collected on such a trip whose terms
     * were removed later (the money is still there).
     *
     * @param due what this trip owes for the order ({@link #ORDER_LINES}); null without terms
     * @param flagged collections of the order on this trip whose delivery is no longer handed over (E15)
     */
    record OrderRow(LocalDate planningDate, UUID tripId, String shipmentNumber, UUID driverId,
            UUID carrierId, UUID orderId, String deliveryResult, String currency, BigDecimal expected,
            BigDecimal cash, BigDecimal transfer, BigDecimal wallet, BigDecimal cheque, BigDecimal credit,
            String references, OffsetDateTime lastCollectedAt, BigDecimal due, BigDecimal pending, long flagged) {
    }

    /** One collection task on one trip, for the export and a trip's detail (V98). */
    record TaskRow(LocalDate planningDate, UUID tripId, String shipmentNumber, UUID driverId, UUID carrierId,
            UUID taskId, String customerName, String documentType, String documentNumber, UUID destinationId,
            String currency, BigDecimal amount, String taskStatus, boolean assignedHere, BigDecimal cash,
            BigDecimal transfer, BigDecimal wallet, BigDecimal cheque, BigDecimal here, BigDecimal elsewhere,
            BigDecimal pending, String references, OffsetDateTime lastCollectedAt) {
    }

    /** Net collected per method for one order on one trip - what the receipt and the message print. */
    record MethodTotal(CashPaymentMethod method, String currency, BigDecimal amount) {
    }

    /** Collections recorded on the given trips, for the driver scorecard: per trip, net and count. */
    record TripNet(UUID tripId, BigDecimal net) {
    }

    /** @return whether the PENDING row at that version was confirmed */
    boolean confirm(UUID companyId, UUID handoverId, long version, UUID confirmedBy, OffsetDateTime at);

    /**
     * The net covered per order (money and credit, corrections included) on every trip but
     * {@code excludedTripId} (null excludes none). Orders with nothing recorded are absent.
     */
    Map<UUID, BigDecimal> coveredByOrders(UUID companyId, Collection<UUID> orderIds, UUID excludedTripId);

    /** {@link #coveredByOrders} for collection tasks (V98). */
    Map<UUID, BigDecimal> coveredByTasks(UUID companyId, Collection<UUID> taskIds, UUID excludedTripId);

    /** Whether anything - a payment or a correction - was ever recorded for the order (V98, E14). */
    boolean existsForOrder(UUID companyId, UUID orderId);

    Optional<CollectionRow> find(UUID companyId, UUID tripId, UUID collectionId);

    Optional<HandoverRow> findHandover(UUID companyId, UUID handoverId);

    /** Every collection of the task, on any trip, oldest first (V98). */
    List<CollectionRow> forTask(UUID companyId, UUID taskId);

    /** Every collection of the trip, oldest first. */
    List<CollectionRow> forTrip(UUID companyId, UUID tripId);

    /** What the driver holds in cash and cheques for the trip in that currency: the net of those methods. */
    BigDecimal handedInNet(UUID companyId, UUID tripId, String currency);

    List<HandoverRow> handoversOfTrip(UUID companyId, UUID tripId);

    CollectionRow insert(NewCollection row);

    /** A first count (supplement 0). */
    HandoverRow insertHandover(UUID companyId, UUID tripId, UUID driverId, String currency,
            BigDecimal expected, BigDecimal handed, String notes, UUID recordedBy, OffsetDateTime recordedAt);

    HandoverRow insertHandover(UUID companyId, UUID tripId, UUID driverId, String currency,
            BigDecimal expected, BigDecimal handed, String notes, UUID recordedBy, OffsetDateTime recordedAt,
            int supplementNumber);

    /** Every live count (PENDING or CONFIRMED) of the trip and currency, first count first (V98). */
    List<HandoverRow> liveHandovers(UUID companyId, UUID tripId, String currency);

    List<MethodTotal> netByMethod(UUID companyId, UUID orderId, UUID tripId);

    List<OrderRow> orderRows(UUID companyId, LocalDate from, LocalDate to, UUID carrierId, UUID driverId,
            UUID tripId, boolean collectOnFailedDelivery);

    /** @return whether the PENDING row at that version was rejected */
    boolean reject(UUID companyId, UUID handoverId, long version, UUID rejectedBy, OffsetDateTime at,
            String reason);

    List<TaskRow> taskRows(UUID companyId, LocalDate from, LocalDate to, UUID carrierId, UUID driverId,
            UUID tripId);

    /** Every trip of the range with cash-on-delivery terms, tasks or collections, one row per currency. */
    List<TripRow> tripRows(UUID companyId, LocalDate from, LocalDate to, UUID carrierId, UUID driverId,
            boolean collectOnFailedDelivery);
}
