package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.domain.DriverAppVocabulary.LoadCheckOutcome;
import com.ebim.tms.planning.domain.DriverAppVocabulary.LoadDiscrepancyKind;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** {@code tms.trip_load_check} and its lines (V82). Every statement names the company. */
@Repository
public class TripLoadCheckStore {

    public record CheckRow(UUID id, UUID tripId, UUID checkedByAppUserId, String checkedByName,
            LoadCheckOutcome outcome, String notes, String photoStorageKey, String photoContentType,
            OffsetDateTime checkedAt, UUID tripExceptionId, String idempotencyKey) {
    }

    public record LineRow(UUID orderId, String orderNumber, UUID orderLineId, String materialCode,
            String materialDescription, String uom, LoadDiscrepancyKind kind, BigDecimal quantity, String reason) {
    }

    public record NewCheck(UUID companyId, UUID tripId, UUID checkedByAppUserId, LoadCheckOutcome outcome,
            String notes, String photoStorageKey, String photoContentType, Long photoSizeBytes, String photoChecksum,
            OffsetDateTime checkedAt, UUID tripExceptionId, String idempotencyKey) {
    }

    public record NewLine(UUID orderId, UUID orderLineId, LoadDiscrepancyKind kind, BigDecimal quantity,
            String reason) {
    }

    private static final String COLUMNS = """
            SELECT c.id, c.trip_id, c.checked_by_app_user_id, u.full_name AS checked_by_name, c.outcome, c.notes,
                   c.photo_storage_key, c.photo_content_type, c.checked_at, c.trip_exception_id, c.idempotency_key
              FROM tms.trip_load_check c
              LEFT JOIN tms.app_user u ON u.id = c.checked_by_app_user_id
            """;

    private final JdbcClient jdbc;

    public TripLoadCheckStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<CheckRow> forTrip(UUID companyId, UUID tripId) {
        return jdbc.sql(COLUMNS + " WHERE c.company_id = :companyId AND c.trip_id = :tripId")
                .param("companyId", companyId).param("tripId", tripId)
                .query(TripLoadCheckStore::check)
                .optional();
    }

    public Optional<CheckRow> findByKey(UUID companyId, UUID userId, String key) {
        return jdbc.sql(COLUMNS + """
                 WHERE c.company_id = :companyId AND c.checked_by_app_user_id = :userId AND c.idempotency_key = :key
                """)
                .param("companyId", companyId).param("userId", userId).param("key", key)
                .query(TripLoadCheckStore::check)
                .optional();
    }

    public List<LineRow> lines(UUID companyId, UUID checkId) {
        return jdbc.sql("""
                SELECT l.order_id, o.order_number, l.order_line_id, ol.material_code, ol.material_description,
                       ol.uom, l.kind, l.quantity, l.reason
                  FROM tms.trip_load_check_line l
                  JOIN tms.transport_order o ON o.id = l.order_id AND o.company_id = l.company_id
                  LEFT JOIN tms.transport_order_line ol ON ol.id = l.order_line_id
                 WHERE l.company_id = :companyId AND l.load_check_id = :checkId
                 ORDER BY o.order_number, ol.line_number NULLS FIRST, l.created_at
                """)
                .param("companyId", companyId).param("checkId", checkId)
                .query((rs, row) -> new LineRow(rs.getObject("order_id", UUID.class), rs.getString("order_number"),
                        rs.getObject("order_line_id", UUID.class), rs.getString("material_code"),
                        rs.getString("material_description"), rs.getString("uom"),
                        LoadDiscrepancyKind.valueOf(rs.getString("kind")), rs.getBigDecimal("quantity"),
                        rs.getString("reason")))
                .list();
    }

    public UUID insert(NewCheck check) {
        return jdbc.sql("""
                INSERT INTO tms.trip_load_check (company_id, trip_id, checked_by_app_user_id, outcome, notes,
                    photo_storage_key, photo_content_type, photo_size_bytes, photo_checksum, checked_at, trip_exception_id,
                    idempotency_key)
                VALUES (:companyId, :tripId, :userId, :outcome, :notes, :photoKey, :photoType, :photoSize,
                    :photoChecksum, :checkedAt, :exceptionId, :key)
                RETURNING id
                """)
                .param("companyId", check.companyId()).param("tripId", check.tripId())
                .param("userId", check.checkedByAppUserId()).param("outcome", check.outcome().name())
                .param("notes", check.notes()).param("photoKey", check.photoStorageKey())
                .param("photoType", check.photoContentType()).param("photoSize", check.photoSizeBytes())
                .param("photoChecksum", check.photoChecksum()).param("checkedAt", check.checkedAt())
                .param("exceptionId", check.tripExceptionId()).param("key", check.idempotencyKey())
                .query(UUID.class)
                .single();
    }

    public void insertLine(UUID companyId, UUID checkId, NewLine line) {
        jdbc.sql("""
                INSERT INTO tms.trip_load_check_line (company_id, load_check_id, order_id, order_line_id, kind,
                    quantity, reason)
                VALUES (:companyId, :checkId, :orderId, :orderLineId, :kind, :quantity, :reason)
                """)
                .param("companyId", companyId).param("checkId", checkId).param("orderId", line.orderId())
                .param("orderLineId", line.orderLineId()).param("kind", line.kind().name())
                .param("quantity", line.quantity()).param("reason", line.reason())
                .update();
    }

    /**
     * The open LOAD_DISCREPANCY exception of the trip - the one the check just opened, or the identical
     * one already open that {@code TripExceptionService} answered with. Read before the check is
     * inserted, because the check is written once and never updated.
     */
    public Optional<UUID> openLoadDiscrepancy(UUID companyId, UUID tripId) {
        return jdbc.sql("""
                SELECT id FROM tms.trip_exception
                 WHERE company_id = :companyId AND trip_id = :tripId AND exception_type = 'LOAD_DISCREPANCY'
                   AND status = 'OPEN'
                 ORDER BY reported_at DESC
                 LIMIT 1
                """)
                .param("companyId", companyId).param("tripId", tripId)
                .query(UUID.class)
                .optional();
    }

    /** Which of these lines belong to which order: the order line ids of the given orders. */
    public List<UUID[]> orderLinePairs(List<UUID> orderIds) {
        if (orderIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("SELECT order_id, id FROM tms.transport_order_line WHERE order_id IN (:orderIds)")
                .param("orderIds", orderIds)
                .query((rs, row) -> new UUID[] {rs.getObject("order_id", UUID.class), rs.getObject("id", UUID.class)})
                .list();
    }

    private static CheckRow check(ResultSet rs, int row) throws SQLException {
        return new CheckRow(rs.getObject("id", UUID.class), rs.getObject("trip_id", UUID.class),
                rs.getObject("checked_by_app_user_id", UUID.class), rs.getString("checked_by_name"),
                LoadCheckOutcome.valueOf(rs.getString("outcome")), rs.getString("notes"),
                rs.getString("photo_storage_key"), rs.getString("photo_content_type"),
                rs.getObject("checked_at", OffsetDateTime.class), rs.getObject("trip_exception_id", UUID.class),
                rs.getString("idempotency_key"));
    }
}
