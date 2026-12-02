package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.shared.reference.CashPaymentMethod;
import java.math.BigDecimal;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * {@code tms.collection_task} (V98, ADR-046) in plain SQL: a debt collected at a stop without a delivery.
 *
 * <p>The row holds the lifecycle the office controls ({@code OPEN} or {@code CANCELLED}) and the trip it is
 * assigned to. What was collected lives in {@code tms.cod_collection}; {@link TaskRow#collected()} is the
 * net read with the row, under the caller's Row Level Security - the office sees every trip, so its figure
 * is whole. The portal asks {@code CodOwnerLedger} for the owner-level figure instead.
 *
 * <p>Every write names the version it expects, so two people editing the same task cannot both succeed.
 */
@Repository
public class CollectionTaskStore {

    /** The statuses of a trip that may still collect: it has not finished and was not cancelled. */
    public static final List<String> UNFINISHED_TRIP = List.of("DRAFT", "CONFIRMED", "READY_FOR_DISPATCH",
            "IN_TRANSIT");

    private final JdbcClient jdbc;

    public CollectionTaskStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A task as stored, with the trip it is on and the net collected for it (every trip, this session). */
    public record TaskRow(UUID id, UUID destinationId, String customerName, String documentType, String documentNumber,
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
    public record NewTask(UUID companyId, UUID destinationId, String customerName, String documentType,
            String documentNumber, String currency, BigDecimal amount, List<CashPaymentMethod> acceptedMethods,
            LocalDate dueDate, LocalDate collectFrom, String notes, String source, String externalSource,
            String externalReference, UUID createdBy, UUID createdByClient) {
    }

    /** The editable fields of a task. */
    public record TaskChange(UUID destinationId, String customerName, String documentType, String documentNumber,
            String currency, BigDecimal amount, List<CashPaymentMethod> acceptedMethods, LocalDate dueDate,
            LocalDate collectFrom, String notes) {
    }

    private static final String SELECT = """
            SELECT tk.id, tk.destination_id, tk.customer_name, tk.document_type, tk.document_number, tk.currency,
                   tk.amount, tk.accepted_methods, tk.due_date, tk.collect_from, tk.notes, tk.source,
                   tk.external_source, tk.external_reference, tk.status, tk.cancel_reason, tk.cancelled_at,
                   tk.trip_id, tk.trip_stop_id, tk.assignment_source, tk.assigned_at, tk.version, tk.created_at,
                   tk.updated_at,
                   COALESCE((SELECT SUM(c.amount) FROM tms.cod_collection c
                              WHERE c.company_id = tk.company_id AND c.collection_task_id = tk.id), 0) AS collected,
                   t.shipment_number, t.status AS trip_status, t.planning_date AS trip_planning_date
              FROM tms.collection_task tk
              LEFT JOIN tms.trip t ON t.id = tk.trip_id AND t.company_id = tk.company_id
            """;

    public TaskRow insert(NewTask task) {
        UUID id = jdbc.sql("""
                INSERT INTO tms.collection_task
                       (company_id, destination_id, customer_name, document_type, document_number, currency, amount,
                        accepted_methods, due_date, collect_from, notes, source, external_source, external_reference,
                        created_by, created_by_client, updated_by, updated_by_client)
                VALUES (:companyId, :destinationId, :customerName, :documentType, :documentNumber, :currency, :amount,
                        CAST(:methods AS text[]), :dueDate, :collectFrom, :notes, :source, :externalSource,
                        :externalReference, :createdBy, :createdByClient, :createdBy, :createdByClient)
                RETURNING id
                """)
                .param("companyId", task.companyId())
                .param("destinationId", task.destinationId())
                .param("customerName", task.customerName())
                .param("documentType", task.documentType())
                .param("documentNumber", task.documentNumber())
                .param("currency", task.currency())
                .param("amount", task.amount())
                .param("methods", methodsLiteral(task.acceptedMethods()))
                .param("dueDate", task.dueDate())
                .param("collectFrom", task.collectFrom())
                .param("notes", task.notes())
                .param("source", task.source())
                .param("externalSource", task.externalSource())
                .param("externalReference", task.externalReference())
                .param("createdBy", task.createdBy())
                .param("createdByClient", task.createdByClient())
                .query(UUID.class)
                .single();
        return find(task.companyId(), id).orElseThrow();
    }

    public Optional<TaskRow> find(UUID companyId, UUID id) {
        return jdbc.sql(SELECT + " WHERE tk.company_id = :companyId AND tk.id = :id")
                .param("companyId", companyId)
                .param("id", id)
                .query((rs, n) -> task(rs))
                .optional();
    }

    /**
     * Locks the task's row ({@code FOR UPDATE}): two payments of the same task, or a payment and an office
     * edit, serialise here. A carrier session may lock a task of its own trip (V98 policy) and nothing else.
     *
     * @return whether the row exists and is visible to the caller
     */
    public boolean lock(UUID companyId, UUID id) {
        return jdbc.sql("SELECT id FROM tms.collection_task WHERE company_id = :companyId AND id = :id FOR UPDATE")
                .param("companyId", companyId)
                .param("id", id)
                .query(UUID.class)
                .optional()
                .isPresent();
    }

    public Optional<TaskRow> findByExternal(UUID companyId, String externalSource, String externalReference) {
        return jdbc.sql(SELECT + """
                 WHERE tk.company_id = :companyId AND tk.external_source = :externalSource
                   AND tk.external_reference = :externalReference
                """)
                .param("companyId", companyId)
                .param("externalSource", externalSource)
                .param("externalReference", externalReference)
                .query((rs, n) -> task(rs))
                .optional();
    }

    /** The office's list: newest collect-from first, at most {@code limit} rows. */
    public List<TaskRow> list(UUID companyId, String status, String query, UUID tripId, LocalDate from, LocalDate to,
            int limit) {
        String like = query == null || query.isBlank() ? null
                : "%" + query.trim().toLowerCase(java.util.Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%")
                        .replace("_", "\\_") + "%";
        return jdbc.sql("SELECT * FROM (" + SELECT + """
                 WHERE tk.company_id = :companyId
                   AND (CAST(:tripId AS uuid) IS NULL OR tk.trip_id = CAST(:tripId AS uuid))
                   AND (CAST(:from AS date) IS NULL OR tk.collect_from >= CAST(:from AS date))
                   AND (CAST(:to AS date) IS NULL OR tk.collect_from <= CAST(:to AS date))
                   AND (CAST(:like AS text) IS NULL
                        OR lower(tk.customer_name) LIKE CAST(:like AS text)
                        OR lower(tk.document_number) LIKE CAST(:like AS text)
                        OR lower(COALESCE(tk.external_reference, '')) LIKE CAST(:like AS text))
                ) listed
                 WHERE CAST(:status AS text) IS NULL
                    OR (CAST(:status AS text) = 'CANCELLED' AND status = 'CANCELLED')
                    OR (status = 'OPEN' AND CAST(:status AS text) = 'COLLECTED' AND collected >= amount)
                    OR (status = 'OPEN' AND CAST(:status AS text) = 'PARTIAL' AND collected > 0 AND collected < amount)
                    OR (status = 'OPEN' AND CAST(:status AS text) = 'OPEN' AND collected <= 0)
                 ORDER BY collect_from DESC, created_at DESC
                 LIMIT :limit
                """)
                .param("companyId", companyId)
                .param("tripId", tripId)
                .param("from", from)
                .param("to", to)
                .param("like", like)
                .param("status", status)
                .param("limit", limit)
                .query((rs, n) -> task(rs))
                .list();
    }

    /** The tasks assigned to a trip (the portal's stops and the trip's report detail). */
    public List<TaskRow> forTrip(UUID companyId, UUID tripId) {
        return jdbc.sql(SELECT + """
                 WHERE tk.company_id = :companyId AND tk.trip_id = :tripId
                 ORDER BY tk.document_number, tk.created_at
                """)
                .param("companyId", companyId)
                .param("tripId", tripId)
                .query((rs, n) -> task(rs))
                .list();
    }

    /** The tasks assigned to any of the trips. */
    public List<TaskRow> forTrips(UUID companyId, Collection<UUID> tripIds) {
        if (tripIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql(SELECT + """
                 WHERE tk.company_id = :companyId AND tk.trip_id = ANY (ARRAY[:tripIds]::uuid[])
                 ORDER BY tk.document_number, tk.created_at
                """)
                .param("companyId", companyId)
                .param("tripIds", List.copyOf(tripIds))
                .query((rs, n) -> task(rs))
                .list();
    }

    /** @return whether the row at that version was changed */
    public boolean update(UUID companyId, UUID id, long version, TaskChange change, String source, UUID updatedBy,
            UUID updatedByClient) {
        return jdbc.sql("""
                UPDATE tms.collection_task
                   SET destination_id = :destinationId, customer_name = :customerName, document_type = :documentType,
                       document_number = :documentNumber, currency = :currency, amount = :amount,
                       accepted_methods = CAST(:methods AS text[]), due_date = :dueDate, collect_from = :collectFrom,
                       notes = :notes, source = :source, updated_by = :updatedBy, updated_by_client = :updatedByClient,
                       version = version + 1, updated_at = now()
                 WHERE company_id = :companyId AND id = :id AND version = :version
                """)
                .param("destinationId", change.destinationId())
                .param("customerName", change.customerName())
                .param("documentType", change.documentType())
                .param("documentNumber", change.documentNumber())
                .param("currency", change.currency())
                .param("amount", change.amount())
                .param("methods", methodsLiteral(change.acceptedMethods()))
                .param("dueDate", change.dueDate())
                .param("collectFrom", change.collectFrom())
                .param("notes", change.notes())
                .param("source", source)
                .param("updatedBy", updatedBy)
                .param("updatedByClient", updatedByClient)
                .param("companyId", companyId)
                .param("id", id)
                .param("version", version)
                .update() == 1;
    }

    /** @return whether the open row at that version was cancelled (and taken off its trip) */
    public boolean cancel(UUID companyId, UUID id, long version, String reason, OffsetDateTime at, UUID updatedBy,
            UUID updatedByClient) {
        return jdbc.sql("""
                UPDATE tms.collection_task
                   SET status = 'CANCELLED', cancel_reason = :reason, cancelled_at = :at,
                       trip_id = NULL, trip_stop_id = NULL, assignment_source = NULL, assigned_at = NULL,
                       updated_by = :updatedBy, updated_by_client = :updatedByClient,
                       version = version + 1, updated_at = now()
                 WHERE company_id = :companyId AND id = :id AND version = :version AND status = 'OPEN'
                """)
                .param("reason", reason)
                .param("at", at)
                .param("updatedBy", updatedBy)
                .param("updatedByClient", updatedByClient)
                .param("companyId", companyId)
                .param("id", id)
                .param("version", version)
                .update() == 1;
    }

    /**
     * Puts the task on a trip's stop, or takes it off ({@code tripId} null).
     *
     * @return whether the open row at that version was changed
     */
    public boolean assign(UUID companyId, UUID id, long version, UUID tripId, UUID stopId, String assignmentSource,
            OffsetDateTime at) {
        return jdbc.sql("""
                UPDATE tms.collection_task
                   SET trip_id = :tripId, trip_stop_id = :stopId, assignment_source = :assignmentSource,
                       assigned_at = :at, version = version + 1, updated_at = now()
                 WHERE company_id = :companyId AND id = :id AND version = :version AND status = 'OPEN'
                """)
                .param("tripId", tripId)
                .param("stopId", stopId)
                .param("assignmentSource", tripId == null ? null : assignmentSource)
                .param("at", tripId == null ? null : at)
                .param("companyId", companyId)
                .param("id", id)
                .param("version", version)
                .update() == 1;
    }

    /** A trip that may collect a task: unfinished, with a stop at the task's destination. */
    public record TripCandidate(UUID tripId, String shipmentNumber, String tripNumber, LocalDate planningDate,
            String status, UUID stopId, int stopSequence, UUID driverId, UUID carrierId) {
    }

    /**
     * The unfinished trips with a stop at {@code destinationId}, planned on or after {@code fromDate}, the
     * earliest first - the first is where auto-assignment puts the task.
     */
    public List<TripCandidate> candidateTrips(UUID companyId, UUID destinationId, LocalDate fromDate) {
        return jdbc.sql("""
                SELECT t.id AS trip_id, t.shipment_number, t.trip_number, t.planning_date, t.status,
                       s.id AS stop_id, s.sequence, t.driver_id, COALESCE(t.carrier_id, t.accepted_carrier_id) AS carrier_id
                  FROM tms.trip t
                  JOIN tms.trip_stop s ON s.trip_id = t.id AND s.company_id = t.company_id
                 WHERE t.company_id = :companyId AND s.destination_id = :destinationId
                   AND t.status IN ('DRAFT', 'CONFIRMED', 'READY_FOR_DISPATCH', 'IN_TRANSIT')
                   AND t.planning_date >= :fromDate
                 ORDER BY t.planning_date, (t.status = 'DRAFT'), t.created_at
                 LIMIT 50
                """)
                .param("companyId", companyId)
                .param("destinationId", destinationId)
                .param("fromDate", fromDate)
                .query((rs, n) -> new TripCandidate(rs.getObject("trip_id", UUID.class), rs.getString("shipment_number"),
                        rs.getString("trip_number"), rs.getObject("planning_date", LocalDate.class),
                        rs.getString("status"), rs.getObject("stop_id", UUID.class), rs.getInt("sequence"),
                        rs.getObject("driver_id", UUID.class), rs.getObject("carrier_id", UUID.class)))
                .list();
    }

    /**
     * The open, not fully collected tasks of these destinations that a trip planned on {@code planningDate}
     * may take: unassigned, or still on a trip that finished or was cancelled without collecting them.
     */
    public List<TaskRow> assignableFor(UUID companyId, Collection<UUID> destinationIds, LocalDate planningDate) {
        if (destinationIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("SELECT * FROM (" + SELECT + """
                 WHERE tk.company_id = :companyId AND tk.status = 'OPEN'
                   AND tk.destination_id = ANY (ARRAY[:destinationIds]::uuid[])
                   AND tk.collect_from <= :planningDate
                   AND (tk.trip_id IS NULL OR t.status IN ('COMPLETED', 'CANCELLED'))
                ) open_tasks
                 WHERE collected < amount
                 ORDER BY collect_from, created_at
                """)
                .param("companyId", companyId)
                .param("destinationIds", List.copyOf(destinationIds))
                .param("planningDate", planningDate)
                .query((rs, n) -> task(rs))
                .list();
    }

    private static String methodsLiteral(List<CashPaymentMethod> methods) {
        return "{" + String.join(",", methods.stream().map(Enum::name).toList()) + "}";
    }

    private static TaskRow task(ResultSet rs) throws SQLException {
        List<CashPaymentMethod> methods = new ArrayList<>();
        Array array = rs.getArray("accepted_methods");
        if (array != null) {
            for (Object value : (Object[]) array.getArray()) {
                methods.add(CashPaymentMethod.valueOf(String.valueOf(value)));
            }
        }
        return new TaskRow(rs.getObject("id", UUID.class), rs.getObject("destination_id", UUID.class),
                rs.getString("customer_name"), rs.getString("document_type"), rs.getString("document_number"),
                rs.getString("currency"), rs.getBigDecimal("amount"), List.copyOf(methods),
                rs.getObject("due_date", LocalDate.class), rs.getObject("collect_from", LocalDate.class),
                rs.getString("notes"), rs.getString("source"), rs.getString("external_source"),
                rs.getString("external_reference"), rs.getString("status"), rs.getString("cancel_reason"),
                rs.getObject("cancelled_at", OffsetDateTime.class), rs.getObject("trip_id", UUID.class),
                rs.getObject("trip_stop_id", UUID.class), rs.getString("assignment_source"),
                rs.getObject("assigned_at", OffsetDateTime.class), rs.getLong("version"),
                rs.getObject("created_at", OffsetDateTime.class), rs.getObject("updated_at", OffsetDateTime.class),
                rs.getBigDecimal("collected"), rs.getString("shipment_number"), rs.getString("trip_status"),
                rs.getObject("trip_planning_date", LocalDate.class));
    }
}
