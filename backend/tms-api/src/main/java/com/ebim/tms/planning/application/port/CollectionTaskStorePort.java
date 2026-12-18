package com.ebim.tms.planning.application.port;

import com.ebim.tms.shared.reference.CashPaymentMethod;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where collection tasks are kept ({@code tms.collection_task}, ADR-046). Implemented in {@code infrastructure}
 * over JDBC.
 */
public interface CollectionTaskStorePort {

    /** The statuses of a trip that may still collect: it has not finished and was not cancelled. */
    List<String> UNFINISHED_TRIP = List.of("DRAFT", "CONFIRMED", "READY_FOR_DISPATCH",
            "IN_TRANSIT");

    /** A task as stored, with the trip it is on and the net collected for it (every trip, this session). */
    record TaskRow(UUID id, UUID destinationId, String customerName, String documentType, String documentNumber,
            String currency, BigDecimal amount, List<CashPaymentMethod> acceptedMethods, LocalDate dueDate,
            LocalDate collectFrom, String notes, String source, String externalSource, String externalReference,
            String status, String cancelReason, OffsetDateTime cancelledAt, UUID tripId, UUID tripStopId,
            String assignmentSource, OffsetDateTime assignedAt, long version, OffsetDateTime createdAt,
            OffsetDateTime updatedAt, BigDecimal collected, String shipmentNumber, String tripStatus,
            LocalDate tripPlanningDate) {

        public boolean cancelled() {
            return "CANCELLED".equals(status);
        }

        public BigDecimal remaining() {
            return amount.subtract(collected).max(BigDecimal.ZERO);
        }
    }

    /** What a new task carries; exactly one of {@code createdBy} and {@code createdByClient}. */
    record NewTask(UUID companyId, UUID destinationId, String customerName, String documentType,
            String documentNumber, String currency, BigDecimal amount, List<CashPaymentMethod> acceptedMethods,
            LocalDate dueDate, LocalDate collectFrom, String notes, String source, String externalSource,
            String externalReference, UUID createdBy, UUID createdByClient) {
    }

    /** The editable fields of a task. */
    record TaskChange(UUID destinationId, String customerName, String documentType, String documentNumber,
            String currency, BigDecimal amount, List<CashPaymentMethod> acceptedMethods, LocalDate dueDate,
            LocalDate collectFrom, String notes) {
    }

    /** A trip that may collect a task: unfinished, with a stop at the task's destination. */
    record TripCandidate(UUID tripId, String shipmentNumber, String tripNumber, LocalDate planningDate,
            String status, UUID stopId, int stopSequence, UUID driverId, UUID carrierId) {
    }

    /**
     * Puts the task on a trip's stop, or takes it off ({@code tripId} null).
     *
     * @return whether the open row at that version was changed
     */
    boolean assign(UUID companyId, UUID id, long version, UUID tripId, UUID stopId, String assignmentSource,
            OffsetDateTime at);

    /**
     * The open, not fully collected tasks of these destinations that a trip planned on {@code planningDate}
     * may take: unassigned, or still on a trip that finished or was cancelled without collecting them.
     */
    List<TaskRow> assignableFor(UUID companyId, Collection<UUID> destinationIds, LocalDate planningDate);

    /** @return whether the open row at that version was cancelled (and taken off its trip) */
    boolean cancel(UUID companyId, UUID id, long version, String reason, OffsetDateTime at, UUID updatedBy,
            UUID updatedByClient);

    /**
     * The unfinished trips with a stop at {@code destinationId}, planned on or after {@code fromDate}, the
     * earliest first - the first is where auto-assignment puts the task.
     */
    List<TripCandidate> candidateTrips(UUID companyId, UUID destinationId, LocalDate fromDate);

    Optional<TaskRow> find(UUID companyId, UUID id);

    Optional<TaskRow> findByExternal(UUID companyId, String externalSource, String externalReference);

    /** The tasks assigned to a trip (the portal's stops and the trip's report detail). */
    List<TaskRow> forTrip(UUID companyId, UUID tripId);

    TaskRow insert(NewTask task);

    /** The office's list: newest collect-from first, at most {@code limit} rows. */
    List<TaskRow> list(UUID companyId, String status, String query, UUID tripId, LocalDate from, LocalDate to,
            int limit);

    /**
     * Locks the task's row ({@code FOR UPDATE}): two payments of the same task, or a payment and an office
     * edit, serialise here. A carrier session may lock a task of its own trip (V98 policy) and nothing else.
     *
     * @return whether the row exists and is visible to the caller
     */
    boolean lock(UUID companyId, UUID id);

    /** @return whether the row at that version was changed */
    boolean update(UUID companyId, UUID id, long version, TaskChange change, String source, UUID updatedBy,
            UUID updatedByClient);
}
