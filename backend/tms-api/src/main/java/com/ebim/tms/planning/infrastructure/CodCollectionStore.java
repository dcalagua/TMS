package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.shared.reference.CashPaymentMethod;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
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

    /** One collection row as stored. */
    public record CollectionRow(UUID id, UUID tripId, UUID tripStopId, UUID orderId, String kind,
            CashPaymentMethod method, String currency, BigDecimal amount, String reference, String notes,
            String reason, OffsetDateTime collectedAt, String source, UUID recordedBy, String voucherStorageKey,
            String voucherContentType, Long voucherSizeBytes, OffsetDateTime createdAt) {

        public boolean hasVoucher() {
            return voucherStorageKey != null;
        }
    }

    /** What a new row carries; the id and the creation instant are the database's. */
    public record NewCollection(UUID companyId, UUID tripId, UUID tripStopId, UUID orderId, String kind,
            CashPaymentMethod method, String currency, BigDecimal amount, String reference, String notes,
            String reason, OffsetDateTime collectedAt, String source, UUID recordedBy, String voucherStorageKey,
            String voucherContentType, Long voucherSizeBytes, String voucherChecksum) {
    }

    private static final String COLLECTION_COLUMNS = """
            id, trip_id, trip_stop_id, order_id, kind, method, currency, amount, reference, notes, reason,
            collected_at, source, recorded_by_app_user_id, voucher_storage_key, voucher_content_type,
            voucher_size_bytes, created_at
            """;

    public CollectionRow insert(NewCollection row) {
        return jdbc.sql("""
                INSERT INTO tms.cod_collection
                       (company_id, trip_id, trip_stop_id, order_id, kind, method, currency, amount, reference, notes,
                        reason, collected_at, source, recorded_by_app_user_id, voucher_storage_key,
                        voucher_content_type, voucher_size_bytes, voucher_checksum)
                VALUES (:companyId, :tripId, :stopId, :orderId, :kind, :method, :currency, :amount, :reference, :notes,
                        :reason, :collectedAt, :source, :recordedBy, :voucherKey, :voucherType, :voucherSize,
                        :voucherChecksum)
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
    public record HandoverRow(UUID id, UUID tripId, UUID driverId, String currency, BigDecimal expectedAmount,
            BigDecimal handedAmount, BigDecimal difference, String status, String notes, UUID recordedBy,
            OffsetDateTime recordedAt, UUID confirmedBy, OffsetDateTime confirmedAt, UUID rejectedBy,
            OffsetDateTime rejectedAt, String rejectionReason, long version) {
    }

    private static final String HANDOVER_COLUMNS = """
            id, trip_id, driver_id, currency, expected_amount, handed_amount, difference, status, notes,
            recorded_by_app_user_id, recorded_at, confirmed_by_app_user_id, confirmed_at, rejected_by_app_user_id,
            rejected_at, rejection_reason, version
            """;

    public HandoverRow insertHandover(UUID companyId, UUID tripId, UUID driverId, String currency,
            BigDecimal expected, BigDecimal handed, String notes, UUID recordedBy, OffsetDateTime recordedAt) {
        return jdbc.sql("""
                INSERT INTO tms.cod_handover
                       (company_id, trip_id, driver_id, currency, expected_amount, handed_amount, notes,
                        recorded_by_app_user_id, recorded_at)
                VALUES (:companyId, :tripId, :driverId, :currency, :expected, :handed, :notes, :recordedBy, :recordedAt)
                """ + " RETURNING " + HANDOVER_COLUMNS)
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

    public Optional<HandoverRow> liveHandover(UUID companyId, UUID tripId, String currency) {
        return jdbc.sql("SELECT " + HANDOVER_COLUMNS + """
                  FROM tms.cod_handover
                 WHERE company_id = :companyId AND trip_id = :tripId AND currency = :currency
                   AND status IN ('PENDING', 'CONFIRMED')
                """)
                .param("companyId", companyId)
                .param("tripId", tripId)
                .param("currency", currency)
                .query((rs, n) -> handover(rs))
                .optional();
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
     * One trip and currency of the «Cobranza en ruta» report.
     *
     * @param due the terms of the orders handed over on the trip (DELIVERED or PARTIAL)
     * @param pending the terms of the orders on the trip with no result yet
     * @param paid the net collected in money, by every method but CREDIT
     * @param handedIn the net of CASH and CHECK: what the driver must hand in
     */
    public record TripRow(UUID tripId, String shipmentNumber, LocalDate planningDate, String tripStatus,
            UUID driverId, UUID carrierId, String currency, long ordersWithTerms, long ordersDue, BigDecimal due,
            BigDecimal pending, BigDecimal cash, BigDecimal transfer, BigDecimal wallet, BigDecimal cheque,
            BigDecimal credit, BigDecimal paid, BigDecimal handedIn, UUID handoverId, String handoverStatus,
            BigDecimal handedAmount, BigDecimal handoverDifference) {
    }

    /**
     * Every trip of the range with cash-on-delivery terms or collections, one row per currency. The
     * expected side counts an order once per trip carrying it ({@code ACTIVE} assignment); an order whose
     * attempt failed on this trip owes nothing here - it is neither due nor pending.
     */
    public List<TripRow> tripRows(UUID companyId, LocalDate from, LocalDate to, UUID carrierId, UUID driverId) {
        return jdbc.sql("""
                WITH trips AS (
                    SELECT t.id, t.shipment_number, t.planning_date, t.status, t.driver_id,
                           COALESCE(t.carrier_id, t.accepted_carrier_id) AS carrier_id
                      FROM tms.trip t
                     WHERE t.company_id = :companyId
                       AND t.planning_date BETWEEN :from AND :to
                       AND t.status <> 'CANCELLED'
                       AND (CAST(:carrierId AS uuid) IS NULL
                            OR COALESCE(t.carrier_id, t.accepted_carrier_id) = CAST(:carrierId AS uuid))
                       AND (CAST(:driverId AS uuid) IS NULL OR t.driver_id = CAST(:driverId AS uuid))
                ), terms AS (
                    SELECT a.trip_id, cod.currency, a.order_id, cod.amount, d.result
                      FROM tms.trip_order_assignment a
                      JOIN trips t ON t.id = a.trip_id
                      JOIN tms.order_cash_on_delivery cod
                        ON cod.company_id = a.company_id AND cod.order_id = a.order_id
                      LEFT JOIN tms.order_delivery d
                        ON d.company_id = a.company_id AND d.trip_id = a.trip_id AND d.order_id = a.order_id
                     WHERE a.company_id = :companyId AND a.status = 'ACTIVE'
                ), expected AS (
                    SELECT trip_id, currency,
                           COUNT(DISTINCT order_id)                                                  AS orders_with_terms,
                           COUNT(DISTINCT order_id) FILTER (WHERE result IN ('DELIVERED', 'PARTIAL')) AS orders_due,
                           COALESCE(SUM(amount) FILTER (WHERE result IN ('DELIVERED', 'PARTIAL')), 0) AS due,
                           COALESCE(SUM(amount) FILTER (WHERE result IS NULL), 0)                    AS pending
                      FROM terms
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
                ), keyed AS (
                    SELECT trip_id, currency FROM expected
                    UNION
                    SELECT trip_id, currency FROM collected
                )
                SELECT t.id AS trip_id, t.shipment_number, t.planning_date, t.status, t.driver_id, t.carrier_id,
                       k.currency,
                       COALESCE(e.orders_with_terms, 0) AS orders_with_terms, COALESCE(e.orders_due, 0) AS orders_due,
                       COALESCE(e.due, 0) AS due, COALESCE(e.pending, 0) AS pending,
                       COALESCE(c.cash, 0) AS cash, COALESCE(c.transfer, 0) AS transfer,
                       COALESCE(c.wallet, 0) AS wallet, COALESCE(c.cheque, 0) AS cheque,
                       COALESCE(c.credit, 0) AS credit,
                       h.id AS handover_id, h.status AS handover_status, h.handed_amount, h.difference
                  FROM keyed k
                  JOIN trips t ON t.id = k.trip_id
                  LEFT JOIN expected e ON e.trip_id = k.trip_id AND e.currency = k.currency
                  LEFT JOIN collected c ON c.trip_id = k.trip_id AND c.currency = k.currency
                  LEFT JOIN tms.cod_handover h
                    ON h.company_id = :companyId AND h.trip_id = k.trip_id AND h.currency = k.currency
                   AND h.status IN ('PENDING', 'CONFIRMED')
                 ORDER BY t.planning_date DESC, t.shipment_number, k.currency
                """)
                .param("companyId", companyId)
                .param("from", from)
                .param("to", to)
                .param("carrierId", carrierId)
                .param("driverId", driverId)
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
                            rs.getBigDecimal("handed_amount"), rs.getBigDecimal("difference"));
                })
                .list();
    }

    /**
     * One order of the export: its terms and what was collected for it on one trip, by method. Orders
     * with terms on a trip of the range, plus orders collected on such a trip whose terms were removed
     * later (the money is still there).
     */
    public record OrderRow(LocalDate planningDate, UUID tripId, String shipmentNumber, UUID driverId,
            UUID carrierId, UUID orderId, String deliveryResult, String currency, BigDecimal expected,
            BigDecimal cash, BigDecimal transfer, BigDecimal wallet, BigDecimal cheque, BigDecimal credit,
            String references, OffsetDateTime lastCollectedAt) {
    }

    public List<OrderRow> orderRows(UUID companyId, LocalDate from, LocalDate to, UUID carrierId, UUID driverId,
            UUID tripId) {
        return jdbc.sql("""
                WITH trips AS (
                    SELECT t.id, t.shipment_number, t.planning_date, t.driver_id,
                           COALESCE(t.carrier_id, t.accepted_carrier_id) AS carrier_id
                      FROM tms.trip t
                     WHERE t.company_id = :companyId
                       AND (CAST(:tripId AS uuid) IS NOT NULL OR t.planning_date BETWEEN :from AND :to)
                       AND (CAST(:tripId AS uuid) IS NULL OR t.id = CAST(:tripId AS uuid))
                       AND t.status <> 'CANCELLED'
                       AND (CAST(:carrierId AS uuid) IS NULL
                            OR COALESCE(t.carrier_id, t.accepted_carrier_id) = CAST(:carrierId AS uuid))
                       AND (CAST(:driverId AS uuid) IS NULL OR t.driver_id = CAST(:driverId AS uuid))
                ), pairs AS (
                    SELECT a.trip_id, a.order_id
                      FROM tms.trip_order_assignment a
                      JOIN trips t ON t.id = a.trip_id
                      JOIN tms.order_cash_on_delivery cod
                        ON cod.company_id = a.company_id AND cod.order_id = a.order_id
                     WHERE a.company_id = :companyId AND a.status = 'ACTIVE'
                    UNION
                    SELECT c.trip_id, c.order_id
                      FROM tms.cod_collection c
                      JOIN trips t ON t.id = c.trip_id
                     WHERE c.company_id = :companyId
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
                       MAX(c.collected_at)                                              AS last_collected_at
                  FROM pairs p
                  JOIN trips t ON t.id = p.trip_id
                  LEFT JOIN tms.order_cash_on_delivery cod
                    ON cod.company_id = :companyId AND cod.order_id = p.order_id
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
                .query((rs, n) -> new OrderRow(rs.getObject("planning_date", LocalDate.class),
                        rs.getObject("trip_id", UUID.class), rs.getString("shipment_number"),
                        rs.getObject("driver_id", UUID.class), rs.getObject("carrier_id", UUID.class),
                        rs.getObject("order_id", UUID.class), rs.getString("delivery_result"),
                        rs.getString("currency"), rs.getBigDecimal("expected"), rs.getBigDecimal("cash"),
                        rs.getBigDecimal("transfer"), rs.getBigDecimal("wallet"), rs.getBigDecimal("cheque"),
                        rs.getBigDecimal("credit"), rs.getString("refs"),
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
                rs.getObject("created_at", OffsetDateTime.class));
    }

    private static HandoverRow handover(ResultSet rs) throws SQLException {
        return new HandoverRow(rs.getObject("id", UUID.class), rs.getObject("trip_id", UUID.class),
                rs.getObject("driver_id", UUID.class), rs.getString("currency"), rs.getBigDecimal("expected_amount"),
                rs.getBigDecimal("handed_amount"), rs.getBigDecimal("difference"), rs.getString("status"),
                rs.getString("notes"), rs.getObject("recorded_by_app_user_id", UUID.class),
                rs.getObject("recorded_at", OffsetDateTime.class), rs.getObject("confirmed_by_app_user_id", UUID.class),
                rs.getObject("confirmed_at", OffsetDateTime.class), rs.getObject("rejected_by_app_user_id", UUID.class),
                rs.getObject("rejected_at", OffsetDateTime.class), rs.getString("rejection_reason"),
                rs.getLong("version"));
    }
}
