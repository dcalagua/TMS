package com.ebim.tms.planning.application;

import com.ebim.tms.shared.reference.CashPaymentMethod;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** What the «Tareas de cobro» screen reads (V98, ADR-046). Amounts are in the task's currency, never converted. */
public final class CollectionTaskViews {

    private CollectionTaskViews() {
    }

    /**
     * The status the screens show, derived from the stored lifecycle and the ledger: CANCELLED as stored;
     * otherwise COLLECTED once the net covers the amount, PARTIAL once something was collected, else OPEN.
     */
    public static String statusOf(String stored, BigDecimal amount, BigDecimal collected) {
        if ("CANCELLED".equals(stored)) {
            return "CANCELLED";
        }
        if (collected.compareTo(amount) >= 0) {
            return "COLLECTED";
        }
        return collected.signum() > 0 ? "PARTIAL" : "OPEN";
    }

    /**
     * One task.
     *
     * @param status OPEN, PARTIAL, COLLECTED or CANCELLED (derived, see {@link #statusOf})
     * @param collected the net of every payment and correction, on every trip
     * @param collections filled by the read of one task; empty in the list
     */
    public record TaskView(UUID id, UUID destinationId, String destinationCode, String destinationName,
            String customerName, String documentType, String documentNumber, String currency, BigDecimal amount,
            List<CashPaymentMethod> acceptedMethods, LocalDate dueDate, LocalDate collectFrom, String notes,
            String source, String externalSource, String externalReference, String status, BigDecimal collected,
            BigDecimal remaining, UUID tripId, UUID tripStopId, String shipmentNumber, String tripStatus,
            LocalDate tripPlanningDate, String assignmentSource, OffsetDateTime assignedAt, String cancelReason,
            OffsetDateTime cancelledAt, long version, OffsetDateTime createdAt, OffsetDateTime updatedAt,
            List<TaskCollectionView> collections) {
    }

    /** The office's list; {@code truncated} when more matched than were returned. */
    public record TaskListView(List<TaskView> items, boolean truncated) {
    }

    /** One payment or correction of the task, with the trip it was taken on. */
    public record TaskCollectionView(UUID id, UUID tripId, String shipmentNumber, String kind, CashPaymentMethod method,
            String currency, BigDecimal amount, String reference, String notes, String reason,
            OffsetDateTime collectedAt, String source, boolean hasVoucher, boolean flagged, UUID collectionTaskId) {
    }

    /** A trip that may collect the task: unfinished, with a stop at its destination. */
    public record TripCandidateView(UUID tripId, String shipmentNumber, String tripNumber, LocalDate planningDate,
            String status, UUID stopId, int stopSequence, String driverName, String carrierName) {
    }
}
