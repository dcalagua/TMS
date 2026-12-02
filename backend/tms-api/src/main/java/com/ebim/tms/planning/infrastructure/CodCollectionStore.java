package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.shared.reference.CashPaymentMethod;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * {@code tms.cod_collection} and {@code tms.cod_handover} (V93, ADR-041) in plain SQL.
 *
 * <p>Collections are append-only - this class has no UPDATE for them, and {@code tms_app} has no grant
 * for one. Hand-overs move PENDING -> CONFIRMED | REJECTED by a guarded UPDATE that names the version
 * and the state it expects, so two people confirming at once cannot both succeed.
 *
 * <p><b>The report statements read {@code tms.order_cash_on_delivery}</b>, which the orders module owns,
 * the way {@code TripLoadCheckStore} reads {@code tms.transport_order}: a read-only join, because asking a
 * port for the terms of every order of a month of trips would ship hundreds of thousands of ids across
 * a Java boundary to answer one {@code GROUP BY} (ADR-041 section 5). Nothing here writes that table.
 */
@Repository
public class CodCollectionStore {

    private final JdbcClient jdbc;

    public CodCollectionStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // --- collections ---------------------------------------------------------------------

    /**
     * One collection row as stored. Exactly one of {@code orderId} and {@code collectionTaskId} is set
     * (V98, ADR-046): a payment for an order on delivery, or for a collection task.
     */
    public record CollectionRow(UUID id, UUID tripId, UUID tripStopId, UUID orderId, String kind,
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
    public record NewCollection(UUID companyId, UUID tripId, UUID tripStopId, UUID orderId, String kind,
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

    private static final String COLLECTION_COLUMNS = """
            id, trip_id, trip_stop_id, order_id, kind, method, currency, amount, reference, notes, reason,
            collected_at, source, recorded_by_app_user_id, voucher_storage_key, voucher_content_type,
            voucher_size_bytes, created_at, collection_task_id
            """;

    public CollectionRow insert(NewCollection row) {
        return jdbc.sql("""
                INSERT INTO tms.cod_collection
                       (company_id, trip_id, trip_stop_id, order_id, kind, method, currency, amount, reference, notes,
                        reason, collected_at, source, recorded_by_app_user_id, voucher_storage_key,
                        voucher_content_type, voucher_size_bytes, voucher_checksum, collection_task_id)
                VALUES (:companyId, :tripId, :stopId, :orderId, :kind, :method, :currency, :amount, :reference, :notes,
                        :reason, :collectedAt, :source, :recordedBy, :voucherKey, :voucherType, :voucherSize,
                        :voucherChecksum, :taskId)
                """ + " RETURNING " + COLLECTION_COLUMNS)
                .param("companyId", row.companyId())
                .param("tripId", row.tripId())
                .param("stopId", row.tripStopId())
                .param("orderId", row.orderId())
                .param("kind", row.kind())
                .param("method", row.method().name())
                .param("currency", row.currency())
                .param("amount", row.amount())
                .param("reference", row.reference())
                .param("notes", row.notes())
                .param("reason", row.reason())
                .param("collectedAt", row.collectedAt())
                .param("source", row.source())
                .param("recordedBy", row.recordedBy())
                .param("voucherKey", row.voucherStorageKey())
                .param("voucherType", row.voucherContentType())
                .param("voucherSize", row.voucherSizeBytes())
                .param("voucherChecksum", row.voucherChecksum())
                .param("taskId", row.collectionTaskId())
                .query((rs, n) -> collection(rs))
                .single();
    }

    /** Every collection of the trip, oldest first. */
    public List<CollectionRow> forTrip(UUID companyId, UUID tripId) {
        return jdbc.sql("SELECT " + COLLECTION_COLUMNS + """
                  FROM tms.cod_collection
                 WHERE company_id = :companyId AND trip_id = :tripId
                 ORDER BY collected_at, created_at
                """)
                .param("companyId", companyId)
                .param("tripId", tripId)
                .query((rs, n) -> collection(rs))
                .list();
    }

    /** Every collection of the order, on any trip, oldest first. */
    public List<CollectionRow> forOrder(UUID companyId, UUID orderId) {
        return jdbc.sql("SELECT " + COLLECTION_COLUMNS + """
                  FROM tms.cod_collection
                 WHERE company_id = :companyId AND order_id = :orderId
                 ORDER BY collected_at, created_at
                """)
                .param("companyId", companyId)
                .param("orderId", orderId)
                .query((rs, n) -> collection(rs))
                .list();
    }

    /** Every collection of the task, on any trip, oldest first (V98). */
    public List<CollectionRow> forTask(UUID companyId, UUID taskId) {
        return jdbc.sql("SELECT " + COLLECTION_COLUMNS + """
                  FROM tms.cod_collection
                 WHERE company_id = :companyId AND collection_task_id = :taskId
                 ORDER BY collected_at, created_at
                """)
                .param("companyId", companyId)
                .param("taskId", taskId)
                .query((rs, n) -> collection(rs))
                .list();
    }

    /** Whether anything - a payment or a correction - was ever recorded for the order (V98, E14). */
    public boolean existsForOrder(UUID companyId, UUID orderId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM tms.cod_collection WHERE company_id = :companyId"
                        + " AND order_id = :orderId)")
                .param("companyId", companyId)
                .param("orderId", orderId)
                .query(Boolean.class)
                .single();
    }

    /**
     * The net covered per order (money and credit, corrections included) on every trip but
     * {@code excludedTripId} (null excludes none). Orders with nothing recorded are absent.
     */
    public Map<UUID, BigDecimal> coveredByOrders(UUID companyId, Collection<UUID> orderIds, UUID excludedTripId) {
        return covered(companyId, "order_id", orderIds, excludedTripId);
    }

    /** {@link #coveredByOrders} for collection tasks (V98). */
    public Map<UUID, BigDecimal> coveredByTasks(UUID companyId, Collection<UUID> taskIds, UUID excludedTripId) {
        return covered(companyId, "collection_task_id", taskIds, excludedTripId);
    }

    private Map<UUID, BigDecimal> covered(UUID companyId, String column, Collection<UUID> ids, UUID excludedTripId) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        Map<UUID, BigDecimal> covered = new HashMap<>();
        // The column is one of two literals chosen above, never request data.
        jdbc.sql("SELECT " + column + " AS subject, SUM(amount) AS net FROM tms.cod_collection"
                        + " WHERE company_id = :companyId AND " + column + " = ANY (ARRAY[:ids]::uuid[])"
                        + " AND (CAST(:excluded AS uuid) IS NULL OR trip_id <> CAST(:excluded AS uuid))"
                        + " GROUP BY " + column)
                .param("companyId", companyId)
                .param("ids", List.copyOf(new java.util.LinkedHashSet<>(ids)))
                .param("excluded", excludedTripId)
                .query((rs, n) -> Map.entry(rs.getObject("subject", UUID.class), rs.getBigDecimal("net")))
                .list()
                .forEach(entry -> covered.put(entry.getKey(), entry.getValue()));
        return covered;
    }

    public Optional<CollectionRow> find(UUID companyId, UUID tripId, UUID collectionId) {
        return jdbc.sql("SELECT " + COLLECTION_COLUMNS + """
                  FROM tms.cod_collection
                 WHERE company_id = :companyId AND trip_id = :tripId AND id = :id
                """)
                .param("companyId", companyId)
                .param("tripId", tripId)
                .param("id", collectionId)
                .query((rs, n) -> collection(rs))
                .optional();
    }

    /** What the driver holds in cash and cheques for the trip in that currency: the net of those methods. */
    public BigDecimal handedInNet(UUID companyId, UUID tripId, String currency) {
        BigDecimal net = jdbc.sql("""
                SELECT COALESCE(SUM(amount), 0)
                  FROM tms.cod_collection
                 WHERE company_id = :companyId AND trip_id = :tripId AND currency = :currency
                   AND method IN ('CASH', 'CHECK')
                """)
                .param("companyId", companyId)
                .param("tripId", tripId)
                .param("currency", currency)
                .query(BigDecimal.class)
                .single();
        return net == null ? BigDecimal.ZERO : net;
    }

    // --- hand-overs ----------------------------------------------------------------------

    /** One hand-over as stored. */
    /**
     * One hand-over as stored. {@code supplementNumber} (V98, E11) is 0 for the first count of the trip
     * and currency, n for the n-th supplementary count of what was collected after it.
     */
    public record HandoverRow(UUID id, UUID tripId, UUID driverId, String currency, BigDecimal expectedAmount,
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

    private static final String HANDOVER_COLUMNS = """
            id, trip_id, driver_id, currency, expected_amount, handed_amount, difference, status, notes,
            recorded_by_app_user_id, recorded_at, confirmed_by_app_user_id, confirmed_at, rejected_by_app_user_id,
            rejected_at, rejection_reason, version, supplement_number
            """;

    /** A first count (supplement 0). */
    public HandoverRow insertHandover(UUID companyId, UUID tripId, UUID driverId, String currency,
            BigDecimal expected, BigDecimal handed, String notes, UUID recordedBy, OffsetDateTime recordedAt) {
        return insertHandover(companyId, tripId, driverId, currency, expected, handed, notes, recordedBy, recordedAt, 0);
    }

    public HandoverRow insertHandover(UUID companyId, UUID tripId, UUID driverId, String currency,
            BigDecimal expected, BigDecimal handed, String notes, UUID recordedBy, OffsetDateTime recordedAt,
            int supplementNumber) {
        return jdbc.sql("""
                INSERT INTO tms.cod_handover
                       (company_id, trip_id, driver_id, currency, expected_amount, handed_amount, notes,
                        recorded_by_app_user_id, recorded_at, supplement_number)
                VALUES (:companyId, :tripId, :driverId, :currency, :expected, :handed, :notes, :recordedBy, :recordedAt,
                        :supplement)
                """ + " RETURNING " + HANDOVER_COLUMNS)
                .param("supplement", supplementNumber)
                .param("companyId", companyId)
                .param("tripId", tripId)
                .param("driverId", driverId)
                .param("currency", currency)
                .param("expected", expected)
                .param("handed", handed)
                .param("notes", notes)
                .param("recordedBy", recordedBy)
                .param("recordedAt", recordedAt)
                .query((rs, n) -> handover(rs))
                .single();
    }

    public Optional<HandoverRow> findHandover(UUID companyId, UUID handoverId) {
        return jdbc.sql("SELECT " + HANDOVER_COLUMNS + " FROM tms.cod_handover WHERE company_id = :companyId AND id = :id")
                .param("companyId", companyId)
                .param("id", handoverId)
                .query((rs, n) -> handover(rs))
                .optional();
    }

    public List<HandoverRow> handoversOfTrip(UUID companyId, UUID tripId) {
        return jdbc.sql("SELECT " + HANDOVER_COLUMNS + """
                  FROM tms.cod_handover
                 WHERE company_id = :companyId AND trip_id = :tripId
                 ORDER BY recorded_at DESC
                """)
                .param("companyId", companyId)
                .param("tripId", tripId)
                .query((rs, n) -> handover(rs))
                .list();
    }

    /** Every live count (PENDING or CONFIRMED) of the trip and currency, first count first (V98). */
    public List<HandoverRow> liveHandovers(UUID companyId, UUID tripId, String currency) {
        return jdbc.sql("SELECT " + HANDOVER_COLUMNS + """
                  FROM tms.cod_handover
                 WHERE company_id = :companyId AND trip_id = :tripId AND currency = :currency
                   AND status IN ('PENDING', 'CONFIRMED')
                 ORDER BY supplement_number
                """)
                .param("companyId", companyId)
                .param("tripId", tripId)
                .param("currency", currency)
                .query((rs, n) -> handover(rs))
                .list();
    }

    /** @return whether the PENDING row at that version was confirmed */
    public boolean confirm(UUID companyId, UUID handoverId, long version, UUID confirmedBy, OffsetDateTime at) {
        return jdbc.sql("""
                UPDATE tms.cod_handover
                   SET status = 'CONFIRMED', confirmed_by_app_user_id = :by, confirmed_at = :at,
                       version = version + 1, updated_at = now()
                 WHERE company_id = :companyId AND id = :id AND version = :version AND status = 'PENDING'
                """)
                .param("by", confirmedBy)
                .param("at", at)
                .param("companyId", companyId)
                .param("id", handoverId)
                .param("version", version)
                .update() == 1;
    }

    /** @return whether the PENDING row at that version was rejected */
    public boolean reject(UUID companyId, UUID handoverId, long version, UUID rejectedBy, OffsetDateTime at,
            String reason) {
        return jdbc.sql("""
                UPDATE tms.cod_handover
                   SET status = 'REJECTED', rejected_by_app_user_id = :by, rejected_at = :at,
                       rejection_reason = :reason, version = version + 1, updated_at = now()
                 WHERE company_id = :companyId AND id = :id AND version = :version AND status = 'PENDING'
                """)
                .param("by", rejectedBy)
                .param("at", at)
                .param("reason", reason)
                .param("companyId", companyId)
                .param("id", handoverId)
                .param("version", version)
                .update() == 1;
    }

    // --- reports -------------------------------------------------------------------------

    /**
     * The trips of a report range: one company, the operating days, not cancelled, optionally one carrier
     * and one driver - or exactly one trip when {@code :tripId} is set.
     */
    private static final String TRIPS = """
            WITH trips AS (
                SELECT t.id, t.shipment_number, t.planning_date, t.status, t.driver_id,
                       COALESCE(t.carrier_id, t.accepted_carrier_id) AS carrier_id
                  FROM tms.trip t
                 WHERE t.company_id = :companyId
                   AND (CAST(:tripId AS uuid) IS NOT NULL OR t.planning_date BETWEEN :from AND :to)
                   AND (CAST(:tripId AS uuid) IS NULL OR t.id = CAST(:tripId AS uuid))
                   AND t.status <> 'CANCELLED'
                   AND (CAST(:carrierId AS uuid) IS NULL
                        OR COALESCE(t.carrier_id, t.accepted_carrier_id) = CAST(:carrierId AS uuid))
                   AND (CAST(:driverId AS uuid) IS NULL OR t.driver_id = CAST(:driverId AS uuid))
            )
            """;

    /**
     * What each order with terms owes on each trip of the range (V98, E14): an order is counted ONCE.
     *
     * <ul>
     *   <li>On the order's latest trip (by operating day) its remaining balance is due once the goods were
     *       handed over (DELIVERED or PARTIAL), or pending while no result is recorded. The remaining balance
     *       is the terms less what was covered on its OTHER trips and less what a live redelivery order
     *       ({@code <root>-R<n>}, V95) carried away in its own terms.</li>
     *   <li>On every other trip - an earlier attempt, a failed one, a trip it only has collections on - what
     *       was legitimately taken there is what was due there: the rest travelled on.</li>
     * </ul>
     *
     * A single-trip order is therefore due its terms when handed over, as in V93. The join of
     * {@code tms.order_cash_on_delivery} and {@code tms.transport_order} is the deliberate read-only
     * cross-module read of ADR-041 section 5.
     */
    private static final String ORDER_LINES = """
            , scoped_orders AS (
                SELECT a.order_id
                  FROM tms.trip_order_assignment a JOIN trips t ON t.id = a.trip_id
                 WHERE a.company_id = :companyId AND a.status = 'ACTIVE'
                UNION
                SELECT c.order_id
                  FROM tms.cod_collection c JOIN trips t ON t.id = c.trip_id
                 WHERE c.company_id = :companyId AND c.order_id IS NOT NULL
            ), order_recency AS (
                SELECT a.trip_id, a.order_id,
                       ROW_NUMBER() OVER (PARTITION BY a.order_id
                                          ORDER BY tt.planning_date DESC, tt.created_at DESC, a.trip_id DESC) AS recency
                  FROM tms.trip_order_assignment a
                  JOIN tms.trip tt ON tt.id = a.trip_id AND tt.company_id = a.company_id
                 WHERE a.company_id = :companyId AND a.status = 'ACTIVE' AND tt.status <> 'CANCELLED'
                   AND a.order_id IN (SELECT order_id FROM scoped_orders)
            ), order_cov AS (
                SELECT c.order_id, c.trip_id, SUM(c.amount) AS amount
                  FROM tms.cod_collection c
                 WHERE c.company_id = :companyId AND c.order_id IN (SELECT order_id FROM scoped_orders)
                 GROUP BY c.order_id, c.trip_id
            ), order_total AS (
                SELECT order_id, SUM(amount) AS amount FROM order_cov GROUP BY order_id
            ), carried AS (
                SELECT child.redelivery_of_order_id AS order_id, SUM(ccod.amount) AS amount
                  FROM tms.transport_order child
                  JOIN tms.order_cash_on_delivery ccod
                    ON ccod.company_id = child.company_id AND ccod.order_id = child.id
                 WHERE child.company_id = :companyId AND child.status <> 'CANCELLED'
                   AND child.redelivery_of_order_id IN (SELECT order_id FROM scoped_orders)
                 GROUP BY child.redelivery_of_order_id
            ), order_pairs AS (
                SELECT a.trip_id, a.order_id
                  FROM tms.trip_order_assignment a JOIN trips t ON t.id = a.trip_id
                 WHERE a.company_id = :companyId AND a.status = 'ACTIVE'
                UNION
                SELECT c.trip_id, c.order_id
                  FROM tms.cod_collection c JOIN trips t ON t.id = c.trip_id
                 WHERE c.company_id = :companyId AND c.order_id IS NOT NULL
            ), order_lines AS (
                SELECT p.trip_id, p.order_id, cod.currency, cod.amount AS terms, d.result,
                       COALESCE(h.amount, 0) AS here,
                       CASE WHEN r.recency = 1 AND d.result IN ('DELIVERED', 'PARTIAL')
                                 THEN GREATEST(cod.amount - (COALESCE(ot.amount, 0) - COALESCE(h.amount, 0))
                                               - COALESCE(cr.amount, 0), 0)
                            WHEN r.recency = 1 AND d.result IS NULL THEN 0
                            ELSE COALESCE(h.amount, 0) END AS due,
                       CASE WHEN r.recency = 1 AND d.result IS NULL
                                 THEN GREATEST(cod.amount - (COALESCE(ot.amount, 0) - COALESCE(h.amount, 0))
                                               - COALESCE(cr.amount, 0), 0)
                            ELSE 0 END AS pending
                  FROM order_pairs p
                  JOIN tms.order_cash_on_delivery cod ON cod.company_id = :companyId AND cod.order_id = p.order_id
                  LEFT JOIN order_recency r ON r.trip_id = p.trip_id AND r.order_id = p.order_id
                  LEFT JOIN tms.order_delivery d
                    ON d.company_id = :companyId AND d.trip_id = p.trip_id AND d.order_id = p.order_id
                  LEFT JOIN order_cov h ON h.order_id = p.order_id AND h.trip_id = p.trip_id
                  LEFT JOIN order_total ot ON ot.order_id = p.order_id
                  LEFT JOIN carried cr ON cr.order_id = p.order_id
            )
            """;

    /**
     * What each collection task owes on each trip (V98): on the trip it is assigned to, while open, its
     * remaining balance is pending; anything collected on a trip is what was due there. A debt the customer
     * does not pay is not a driver's difference.
     */
    private static final String TASK_LINES = """
            , task_cov AS (
                SELECT c.collection_task_id AS task_id, c.trip_id, SUM(c.amount) AS amount
                  FROM tms.cod_collection c
                 WHERE c.company_id = :companyId AND c.collection_task_id IS NOT NULL
                   AND c.collection_task_id IN (
                       SELECT tk.id FROM tms.collection_task tk JOIN trips t ON t.id = tk.trip_id
                        WHERE tk.company_id = :companyId
                       UNION
                       SELECT c2.collection_task_id FROM tms.cod_collection c2 JOIN trips t ON t.id = c2.trip_id
                        WHERE c2.company_id = :companyId AND c2.collection_task_id IS NOT NULL)
                 GROUP BY c.collection_task_id, c.trip_id
            ), task_total AS (
                SELECT task_id, SUM(amount) AS amount FROM task_cov GROUP BY task_id
            ), task_pairs AS (
                SELECT tk.trip_id, tk.id AS task_id
                  FROM tms.collection_task tk JOIN trips t ON t.id = tk.trip_id
                 WHERE tk.company_id = :companyId
                UNION
                SELECT tc.trip_id, tc.task_id FROM task_cov tc JOIN trips t ON t.id = tc.trip_id
            ), task_lines AS (
                SELECT p.trip_id, p.task_id, tk.currency, tk.amount AS terms, COALESCE(h.amount, 0) AS here,
                       COALESCE(h.amount, 0) AS due,
                       CASE WHEN tk.trip_id = p.trip_id AND tk.status = 'OPEN'
                                 THEN GREATEST(tk.amount - COALESCE(tt.amount, 0), 0)
                            ELSE 0 END AS pending
                  FROM task_pairs p
                  JOIN tms.collection_task tk ON tk.id = p.task_id AND tk.company_id = :companyId
                  LEFT JOIN task_cov h ON h.task_id = p.task_id AND h.trip_id = p.trip_id
                  LEFT JOIN task_total tt ON tt.task_id = p.task_id
            )
            """;

    /**
     * Collections that lost their footing (V98, E15): an order's payment whose delivery on that trip is no
     * longer DELIVERED or PARTIAL - unless it FAILED and the company allows collecting on a failed delivery.
     * Derived, not stored: the ledger is append-only and the flag follows the delivery result.
     */
    private static final String FLAGGED_PREDICATE = """
            c.order_id IS NOT NULL AND c.kind = 'COLLECTION'
            AND (d.result IS NULL OR d.result NOT IN ('DELIVERED', 'PARTIAL'))
            AND NOT (COALESCE(d.result, '') = 'FAILED' AND :onFailed)
            """;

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
    public record TripRow(UUID tripId, String shipmentNumber, LocalDate planningDate, String tripStatus,
            UUID driverId, UUID carrierId, String currency, long ordersWithTerms, long ordersDue, BigDecimal due,
            BigDecimal pending, BigDecimal cash, BigDecimal transfer, BigDecimal wallet, BigDecimal cheque,
            BigDecimal credit, BigDecimal paid, BigDecimal handedIn, UUID handoverId, String handoverStatus,
            BigDecimal handedAmount, BigDecimal handoverDifference, long tasks, long flagged, BigDecimal counted) {

        /** Cash and cheques not in any live count yet. */
        public BigDecimal uncounted() {
            return handedIn.subtract(counted).max(BigDecimal.ZERO);
        }
    }

    /** Every trip of the range with cash-on-delivery terms, tasks or collections, one row per currency. */
    public List<TripRow> tripRows(UUID companyId, LocalDate from, LocalDate to, UUID carrierId, UUID driverId,
            boolean collectOnFailedDelivery) {
        return jdbc.sql(TRIPS + ORDER_LINES + TASK_LINES + """
                , expected AS (
                    SELECT trip_id, currency,
                           COUNT(DISTINCT order_id)                                                  AS orders_with_terms,
                           COUNT(DISTINCT order_id) FILTER (WHERE result IN ('DELIVERED', 'PARTIAL')) AS orders_due,
                           COALESCE(SUM(due), 0)                                                     AS due,
                           COALESCE(SUM(pending), 0)                                                 AS pending
                      FROM order_lines
                     GROUP BY trip_id, currency
                ), task_expected AS (
                    SELECT trip_id, currency, COUNT(DISTINCT task_id) AS tasks,
                           COALESCE(SUM(due), 0) AS due, COALESCE(SUM(pending), 0) AS pending
                      FROM task_lines
                     GROUP BY trip_id, currency
                ), collected AS (
                    SELECT c.trip_id, c.currency,
                           COALESCE(SUM(c.amount) FILTER (WHERE c.method = 'CASH'), 0)      AS cash,
                           COALESCE(SUM(c.amount) FILTER (WHERE c.method = 'TRANSFER'), 0)  AS transfer,
                           COALESCE(SUM(c.amount) FILTER (WHERE c.method = 'YAPE_PLIN'), 0) AS wallet,
                           COALESCE(SUM(c.amount) FILTER (WHERE c.method = 'CHECK'), 0)     AS cheque,
                           COALESCE(SUM(c.amount) FILTER (WHERE c.method = 'CREDIT'), 0)    AS credit
                      FROM tms.cod_collection c
                      JOIN trips t ON t.id = c.trip_id
                     WHERE c.company_id = :companyId
                     GROUP BY c.trip_id, c.currency
                ), flagged AS (
                    SELECT c.trip_id, c.currency, COUNT(*) AS flagged
                      FROM tms.cod_collection c
                      JOIN trips t ON t.id = c.trip_id
                      LEFT JOIN tms.order_delivery d
                        ON d.company_id = c.company_id AND d.trip_stop_id = c.trip_stop_id AND d.order_id = c.order_id
                     WHERE c.company_id = :companyId AND
                """ + FLAGGED_PREDICATE + """
                     GROUP BY c.trip_id, c.currency
                ), counts AS (
                    SELECT h.trip_id, h.currency,
                           SUM(h.handed_amount)   AS handed,
                           SUM(h.difference)      AS difference,
                           SUM(h.expected_amount) AS counted,
                           BOOL_OR(h.status = 'PENDING') AS any_pending,
                           (ARRAY_AGG(h.id ORDER BY (h.status = 'PENDING') DESC, h.supplement_number DESC))[1] AS latest_id
                      FROM tms.cod_handover h
                      JOIN trips t ON t.id = h.trip_id
                     WHERE h.company_id = :companyId AND h.status IN ('PENDING', 'CONFIRMED')
                     GROUP BY h.trip_id, h.currency
                ), keyed AS (
                    SELECT trip_id, currency FROM expected
                    UNION
                    SELECT trip_id, currency FROM task_expected
                    UNION
                    SELECT trip_id, currency FROM collected
                )
                SELECT t.id AS trip_id, t.shipment_number, t.planning_date, t.status, t.driver_id, t.carrier_id,
                       k.currency,
                       COALESCE(e.orders_with_terms, 0) AS orders_with_terms, COALESCE(e.orders_due, 0) AS orders_due,
                       COALESCE(e.due, 0) + COALESCE(te.due, 0) AS due,
                       COALESCE(e.pending, 0) + COALESCE(te.pending, 0) AS pending,
                       COALESCE(c.cash, 0) AS cash, COALESCE(c.transfer, 0) AS transfer,
                       COALESCE(c.wallet, 0) AS wallet, COALESCE(c.cheque, 0) AS cheque,
                       COALESCE(c.credit, 0) AS credit,
                       h.latest_id AS handover_id,
                       CASE WHEN h.latest_id IS NULL THEN NULL WHEN h.any_pending THEN 'PENDING' ELSE 'CONFIRMED' END
                           AS handover_status,
                       h.handed AS handed_amount, h.difference, COALESCE(h.counted, 0) AS counted,
                       COALESCE(te.tasks, 0) AS tasks, COALESCE(f.flagged, 0) AS flagged
                  FROM keyed k
                  JOIN trips t ON t.id = k.trip_id
                  LEFT JOIN expected e ON e.trip_id = k.trip_id AND e.currency = k.currency
                  LEFT JOIN task_expected te ON te.trip_id = k.trip_id AND te.currency = k.currency
                  LEFT JOIN collected c ON c.trip_id = k.trip_id AND c.currency = k.currency
                  LEFT JOIN flagged f ON f.trip_id = k.trip_id AND f.currency = k.currency
                  LEFT JOIN counts h ON h.trip_id = k.trip_id AND h.currency = k.currency
                 ORDER BY t.planning_date DESC, t.shipment_number, k.currency
                """)
                .param("companyId", companyId)
                .param("from", from)
                .param("to", to)
                .param("tripId", (Object) null)
                .param("carrierId", carrierId)
                .param("driverId", driverId)
                .param("onFailed", collectOnFailedDelivery)
                .query((rs, n) -> {
                    BigDecimal cash = rs.getBigDecimal("cash");
                    BigDecimal transfer = rs.getBigDecimal("transfer");
                    BigDecimal wallet = rs.getBigDecimal("wallet");
                    BigDecimal cheque = rs.getBigDecimal("cheque");
                    return new TripRow(rs.getObject("trip_id", UUID.class), rs.getString("shipment_number"),
                            rs.getObject("planning_date", LocalDate.class), rs.getString("status"),
                            rs.getObject("driver_id", UUID.class), rs.getObject("carrier_id", UUID.class),
                            rs.getString("currency"), rs.getLong("orders_with_terms"), rs.getLong("orders_due"),
                            rs.getBigDecimal("due"), rs.getBigDecimal("pending"), cash, transfer, wallet, cheque,
                            rs.getBigDecimal("credit"), cash.add(transfer).add(wallet).add(cheque), cash.add(cheque),
                            rs.getObject("handover_id", UUID.class), rs.getString("handover_status"),
                            rs.getBigDecimal("handed_amount"), rs.getBigDecimal("difference"), rs.getLong("tasks"),
                            rs.getLong("flagged"), rs.getBigDecimal("counted"));
                })
                .list();
    }

    /**
     * One order of the export (or of a trip's detail): its terms and what was collected for it on one trip,
     * by method. Orders with terms on a trip of the range, plus orders collected on such a trip whose terms
     * were removed later (the money is still there).
     *
     * @param due what this trip owes for the order ({@link #ORDER_LINES}); null without terms
     * @param flagged collections of the order on this trip whose delivery is no longer handed over (E15)
     */
    public record OrderRow(LocalDate planningDate, UUID tripId, String shipmentNumber, UUID driverId,
            UUID carrierId, UUID orderId, String deliveryResult, String currency, BigDecimal expected,
            BigDecimal cash, BigDecimal transfer, BigDecimal wallet, BigDecimal cheque, BigDecimal credit,
            String references, OffsetDateTime lastCollectedAt, BigDecimal due, BigDecimal pending, long flagged) {
    }

    public List<OrderRow> orderRows(UUID companyId, LocalDate from, LocalDate to, UUID carrierId, UUID driverId,
            UUID tripId, boolean collectOnFailedDelivery) {
        return jdbc.sql(TRIPS + ORDER_LINES + """
                , pairs AS (
                    SELECT trip_id, order_id FROM order_lines
                    UNION
                    SELECT c.trip_id, c.order_id
                      FROM tms.cod_collection c
                      JOIN trips t ON t.id = c.trip_id
                     WHERE c.company_id = :companyId AND c.order_id IS NOT NULL
                )
                SELECT t.planning_date, t.id AS trip_id, t.shipment_number, t.driver_id, t.carrier_id, p.order_id,
                       d.result AS delivery_result,
                       COALESCE(cod.currency, (SELECT MIN(c2.currency) FROM tms.cod_collection c2
                                                WHERE c2.company_id = :companyId AND c2.trip_id = p.trip_id
                                                  AND c2.order_id = p.order_id)) AS currency,
                       cod.amount AS expected,
                       COALESCE(SUM(c.amount) FILTER (WHERE c.method = 'CASH'), 0)      AS cash,
                       COALESCE(SUM(c.amount) FILTER (WHERE c.method = 'TRANSFER'), 0)  AS transfer,
                       COALESCE(SUM(c.amount) FILTER (WHERE c.method = 'YAPE_PLIN'), 0) AS wallet,
                       COALESCE(SUM(c.amount) FILTER (WHERE c.method = 'CHECK'), 0)     AS cheque,
                       COALESCE(SUM(c.amount) FILTER (WHERE c.method = 'CREDIT'), 0)    AS credit,
                       string_agg(DISTINCT c.reference, ' / ')                          AS refs,
                       MAX(c.collected_at)                                              AS last_collected_at,
                       MAX(ol.due)                                                      AS due,
                       COALESCE(MAX(ol.pending), 0)                                     AS pending,
                       COUNT(c.id) FILTER (WHERE
                """ + FLAGGED_PREDICATE + """
                       )                                                                AS flagged
                  FROM pairs p
                  JOIN trips t ON t.id = p.trip_id
                  LEFT JOIN tms.order_cash_on_delivery cod
                    ON cod.company_id = :companyId AND cod.order_id = p.order_id
                  LEFT JOIN order_lines ol ON ol.trip_id = p.trip_id AND ol.order_id = p.order_id
                  LEFT JOIN tms.order_delivery d
                    ON d.company_id = :companyId AND d.trip_id = p.trip_id AND d.order_id = p.order_id
                  LEFT JOIN tms.cod_collection c
                    ON c.company_id = :companyId AND c.trip_id = p.trip_id AND c.order_id = p.order_id
                 GROUP BY t.planning_date, t.id, t.shipment_number, t.driver_id, t.carrier_id, p.order_id, p.trip_id,
                          d.result, cod.currency, cod.amount
                 ORDER BY t.planning_date, t.shipment_number, p.order_id
                """)
                .param("companyId", companyId)
                .param("from", from)
                .param("to", to)
                .param("carrierId", carrierId)
                .param("driverId", driverId)
                .param("tripId", tripId)
                .param("onFailed", collectOnFailedDelivery)
                .query((rs, n) -> new OrderRow(rs.getObject("planning_date", LocalDate.class),
                        rs.getObject("trip_id", UUID.class), rs.getString("shipment_number"),
                        rs.getObject("driver_id", UUID.class), rs.getObject("carrier_id", UUID.class),
                        rs.getObject("order_id", UUID.class), rs.getString("delivery_result"),
                        rs.getString("currency"), rs.getBigDecimal("expected"), rs.getBigDecimal("cash"),
                        rs.getBigDecimal("transfer"), rs.getBigDecimal("wallet"), rs.getBigDecimal("cheque"),
                        rs.getBigDecimal("credit"), rs.getString("refs"),
                        rs.getObject("last_collected_at", OffsetDateTime.class), rs.getBigDecimal("due"),
                        rs.getBigDecimal("pending"), rs.getLong("flagged")))
                .list();
    }

    /** One collection task on one trip, for the export and a trip's detail (V98). */
    public record TaskRow(LocalDate planningDate, UUID tripId, String shipmentNumber, UUID driverId, UUID carrierId,
            UUID taskId, String customerName, String documentType, String documentNumber, UUID destinationId,
            String currency, BigDecimal amount, String taskStatus, boolean assignedHere, BigDecimal cash,
            BigDecimal transfer, BigDecimal wallet, BigDecimal cheque, BigDecimal here, BigDecimal elsewhere,
            BigDecimal pending, String references, OffsetDateTime lastCollectedAt) {
    }

    public List<TaskRow> taskRows(UUID companyId, LocalDate from, LocalDate to, UUID carrierId, UUID driverId,
            UUID tripId) {
        return jdbc.sql(TRIPS + TASK_LINES + """
                SELECT t.planning_date, t.id AS trip_id, t.shipment_number, t.driver_id, t.carrier_id, tl.task_id,
                       tk.customer_name, tk.document_type, tk.document_number, tk.destination_id, tk.currency,
                       tk.amount, tk.status AS task_status, (tk.trip_id = t.id) AS assigned_here,
                       COALESCE(SUM(c.amount) FILTER (WHERE c.method = 'CASH'), 0)      AS cash,
                       COALESCE(SUM(c.amount) FILTER (WHERE c.method = 'TRANSFER'), 0)  AS transfer,
                       COALESCE(SUM(c.amount) FILTER (WHERE c.method = 'YAPE_PLIN'), 0) AS wallet,
                       COALESCE(SUM(c.amount) FILTER (WHERE c.method = 'CHECK'), 0)     AS cheque,
                       tl.here, COALESCE(tt.amount, 0) - tl.here AS elsewhere, tl.pending,
                       string_agg(DISTINCT c.reference, ' / ') AS refs, MAX(c.collected_at) AS last_collected_at
                  FROM task_lines tl
                  JOIN trips t ON t.id = tl.trip_id
                  JOIN tms.collection_task tk ON tk.id = tl.task_id AND tk.company_id = :companyId
                  LEFT JOIN task_total tt ON tt.task_id = tl.task_id
                  LEFT JOIN tms.cod_collection c
                    ON c.company_id = :companyId AND c.trip_id = tl.trip_id AND c.collection_task_id = tl.task_id
                 GROUP BY t.planning_date, t.id, t.shipment_number, t.driver_id, t.carrier_id, tl.task_id,
                          tk.customer_name, tk.document_type, tk.document_number, tk.destination_id, tk.currency,
                          tk.amount, tk.status, tk.trip_id, tl.here, tt.amount, tl.pending
                 ORDER BY t.planning_date, t.shipment_number, tk.document_number
                """)
                .param("companyId", companyId)
                .param("from", from)
                .param("to", to)
                .param("carrierId", carrierId)
                .param("driverId", driverId)
                .param("tripId", tripId)
                .query((rs, n) -> new TaskRow(rs.getObject("planning_date", LocalDate.class),
                        rs.getObject("trip_id", UUID.class), rs.getString("shipment_number"),
                        rs.getObject("driver_id", UUID.class), rs.getObject("carrier_id", UUID.class),
                        rs.getObject("task_id", UUID.class), rs.getString("customer_name"),
                        rs.getString("document_type"), rs.getString("document_number"),
                        rs.getObject("destination_id", UUID.class), rs.getString("currency"),
                        rs.getBigDecimal("amount"), rs.getString("task_status"), rs.getBoolean("assigned_here"),
                        rs.getBigDecimal("cash"), rs.getBigDecimal("transfer"), rs.getBigDecimal("wallet"),
                        rs.getBigDecimal("cheque"), rs.getBigDecimal("here"), rs.getBigDecimal("elsewhere"),
                        rs.getBigDecimal("pending"), rs.getString("refs"),
                        rs.getObject("last_collected_at", OffsetDateTime.class)))
                .list();
    }

    /** Net collected per method for one order on one trip - what the receipt and the message print. */
    public record MethodTotal(CashPaymentMethod method, String currency, BigDecimal amount) {
    }

    public List<MethodTotal> netByMethod(UUID companyId, UUID orderId, UUID tripId) {
        return jdbc.sql("""
                SELECT method, currency, SUM(amount) AS amount, MAX(collected_at) AS last_at
                  FROM tms.cod_collection
                 WHERE company_id = :companyId AND order_id = :orderId
                   AND (CAST(:tripId AS uuid) IS NULL OR trip_id = CAST(:tripId AS uuid))
                 GROUP BY method, currency
                HAVING SUM(amount) <> 0
                 ORDER BY SUM(amount) DESC
                """)
                .param("companyId", companyId)
                .param("orderId", orderId)
                .param("tripId", tripId)
                .query((rs, n) -> new MethodTotal(CashPaymentMethod.valueOf(rs.getString("method")),
                        rs.getString("currency"), rs.getBigDecimal("amount")))
                .list();
    }

    /** Collections recorded on the given trips, for the driver scorecard: per trip, net and count. */
    public record TripNet(UUID tripId, BigDecimal net) {
    }

    public List<TripNet> netByTrips(UUID companyId, Collection<UUID> tripIds) {
        if (tripIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                SELECT trip_id, SUM(amount) AS net
                  FROM tms.cod_collection
                 WHERE company_id = :companyId AND trip_id = ANY (ARRAY[:tripIds]::uuid[])
                 GROUP BY trip_id
                """)
                .param("companyId", companyId)
                .param("tripIds", List.copyOf(tripIds))
                .query((rs, n) -> new TripNet(rs.getObject("trip_id", UUID.class), rs.getBigDecimal("net")))
                .list();
    }

    private static CollectionRow collection(ResultSet rs) throws SQLException {
        long rawSize = rs.getLong("voucher_size_bytes");
        Long size = rs.wasNull() ? null : rawSize;
        return new CollectionRow(rs.getObject("id", UUID.class), rs.getObject("trip_id", UUID.class),
                rs.getObject("trip_stop_id", UUID.class), rs.getObject("order_id", UUID.class), rs.getString("kind"),
                CashPaymentMethod.valueOf(rs.getString("method")), rs.getString("currency"),
                rs.getBigDecimal("amount"), rs.getString("reference"), rs.getString("notes"), rs.getString("reason"),
                rs.getObject("collected_at", OffsetDateTime.class), rs.getString("source"),
                rs.getObject("recorded_by_app_user_id", UUID.class), rs.getString("voucher_storage_key"),
                rs.getString("voucher_content_type"), size,
                rs.getObject("created_at", OffsetDateTime.class), rs.getObject("collection_task_id", UUID.class));
    }

    private static HandoverRow handover(ResultSet rs) throws SQLException {
        return new HandoverRow(rs.getObject("id", UUID.class), rs.getObject("trip_id", UUID.class),
                rs.getObject("driver_id", UUID.class), rs.getString("currency"), rs.getBigDecimal("expected_amount"),
                rs.getBigDecimal("handed_amount"), rs.getBigDecimal("difference"), rs.getString("status"),
                rs.getString("notes"), rs.getObject("recorded_by_app_user_id", UUID.class),
                rs.getObject("recorded_at", OffsetDateTime.class), rs.getObject("confirmed_by_app_user_id", UUID.class),
                rs.getObject("confirmed_at", OffsetDateTime.class), rs.getObject("rejected_by_app_user_id", UUID.class),
                rs.getObject("rejected_at", OffsetDateTime.class), rs.getString("rejection_reason"),
                rs.getLong("version"), rs.getInt("supplement_number"));
    }
}
