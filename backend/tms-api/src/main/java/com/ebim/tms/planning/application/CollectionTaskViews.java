package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.reference.CashPaymentMethod;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** What the «Tareas de cobro» screen reads (V98, ADR-046). Amounts are in the task's currency, never converted. */
public final class CollectionTaskViews {

    private CollectionTaskViews() {
    }

    /** What the customer owes the money for ({@code ck_collection_task_document_type}, V98). */
    public enum DocumentType {
        INVOICE,
        RECEIPT,
        DEBIT_NOTE,
        OTHER
    }

    /** Who created the task ({@code ck_collection_task_source}, V98). */
    public enum TaskSource {
        OFFICE,
        /** The ERP, through {@code POST /integration/v1/collection-tasks}. */
        INTEGRATION
    }

    /** Who put the task on its trip ({@code ck_collection_task_assignment}, V98). */
    public enum AssignmentSource {
        /** TMS: the earliest unfinished trip that stops at the customer. */
        AUTO,
        OFFICE
    }

    /** What the screens show, derived ({@link #statusOf}): only OPEN and CANCELLED are stored. */
    public enum TaskStatus {
        OPEN,
        PARTIAL,
        COLLECTED,
        CANCELLED
    }

    /**
     * The status the screens show, derived from the stored lifecycle and the ledger: CANCELLED as stored;
     * otherwise COLLECTED once the net covers the amount, PARTIAL once something was collected, else OPEN.
     */
    public static TaskStatus statusOf(String stored, BigDecimal amount, BigDecimal collected) {
        if ("CANCELLED".equals(stored)) {
            return TaskStatus.CANCELLED;
        }
        if (collected.compareTo(amount) >= 0) {
            return TaskStatus.COLLECTED;
        }
        return collected.signum() > 0 ? TaskStatus.PARTIAL : TaskStatus.OPEN;
    }

    /**
     * One task.
     *
     * @param status derived, see {@link #statusOf}
     * @param collected the net of every payment and correction, on every trip
     * @param collections filled by the read of one task; empty in the list
     */
    @DeclaredNullability
    public record TaskView(UUID id, UUID destinationId, @Nullable String destinationCode,
            @Nullable String destinationName, String customerName, DocumentType documentType, String documentNumber,
            String currency, BigDecimal amount, List<CashPaymentMethod> acceptedMethods, @Nullable LocalDate dueDate,
            LocalDate collectFrom, @Nullable String notes, TaskSource source, @Nullable String externalSource,
            @Nullable String externalReference, TaskStatus status, BigDecimal collected,
            BigDecimal remaining, @Nullable UUID tripId, @Nullable UUID tripStopId, @Nullable String shipmentNumber,
            @Nullable TripStatus tripStatus, @Nullable LocalDate tripPlanningDate,
            @Nullable AssignmentSource assignmentSource, @Nullable OffsetDateTime assignedAt,
            @Nullable String cancelReason, @Nullable OffsetDateTime cancelledAt, long version, OffsetDateTime createdAt,
            OffsetDateTime updatedAt, List<TaskCollectionView> collections) {
    }

    /** The office's list; {@code truncated} when more matched than were returned. */
    @DeclaredNullability
    public record TaskListView(List<TaskView> items, boolean truncated) {
    }

    /** One payment or correction of the task, with the trip it was taken on. */
    @DeclaredNullability
    public record TaskCollectionView(UUID id, UUID tripId, @Nullable String shipmentNumber,
            CodViews.CollectionKind kind, CashPaymentMethod method,
            String currency, BigDecimal amount, @Nullable String reference, @Nullable String notes,
            @Nullable String reason, OffsetDateTime collectedAt, CodViews.CollectionSource source, boolean hasVoucher,
            boolean flagged, UUID collectionTaskId) {
    }

    /** A trip that may collect the task: unfinished, with a stop at its destination. */
    @DeclaredNullability
    public record TripCandidateView(UUID tripId, String shipmentNumber, String tripNumber, LocalDate planningDate,
            TripStatus status, UUID stopId, int stopSequence, @Nullable String driverName,
            @Nullable String carrierName) {
    }
}
