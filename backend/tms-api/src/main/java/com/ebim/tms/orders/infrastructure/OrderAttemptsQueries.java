package com.ebim.tms.orders.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The batched reads behind «Reprogramado (n)» and the redelivery chain (migration V95, ADR-043): one
 * query per question for a whole page of orders, never one per row. Every query names the company.
 */
@Repository
public class OrderAttemptsQueries {

    private final JdbcClient jdbc;

    public OrderAttemptsQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** How many times an order was rescheduled, and the last time. */
    public record RescheduleRow(UUID orderId, int count, LocalDate fromServiceDate, LocalDate toServiceDate,
            String reasonCode, OffsetDateTime createdAt) {
    }

    /** An order of the chain: its id, number, status and the order it redelivers. */
    public record ChainRow(UUID id, String orderNumber, String status, UUID redeliveryOfOrderId) {
    }

    public Map<UUID, RescheduleRow> reschedules(UUID companyId, Collection<UUID> orderIds) {
        Map<UUID, RescheduleRow> byOrder = new HashMap<>();
        if (orderIds.isEmpty()) {
            return byOrder;
        }
        jdbc.sql("""
                SELECT DISTINCT ON (order_id) order_id,
                       count(*) OVER (PARTITION BY order_id) AS reschedules,
                       from_service_date, to_service_date, reason_code, created_at
                  FROM tms.order_reschedule
                 WHERE company_id = :companyId AND order_id IN (:orderIds)
                 ORDER BY order_id, created_at DESC, id
                """)
                .param("companyId", companyId).param("orderIds", orderIds)
                .query((ResultSet rs, int row) -> {
                    RescheduleRow found = new RescheduleRow(rs.getObject("order_id", UUID.class),
                            rs.getInt("reschedules"), rs.getObject("from_service_date", LocalDate.class),
                            rs.getObject("to_service_date", LocalDate.class), rs.getString("reason_code"),
                            rs.getObject("created_at", OffsetDateTime.class));
                    byOrder.put(found.orderId(), found);
                    return found;
                }).list();
        return byOrder;
    }

    /** The orders with these ids (the parents a page of redeliveries points at). */
    public Map<UUID, ChainRow> byIds(UUID companyId, Collection<UUID> ids) {
        Map<UUID, ChainRow> byId = new HashMap<>();
        if (ids.isEmpty()) {
            return byId;
        }
        jdbc.sql("""
                SELECT id, order_number, status, redelivery_of_order_id
                  FROM tms.transport_order
                 WHERE company_id = :companyId AND id IN (:ids)
                """)
                .param("companyId", companyId).param("ids", ids)
                .query((ResultSet rs, int row) -> {
                    ChainRow found = chainRow(rs);
                    byId.put(found.id(), found);
                    return found;
                }).list();
        return byId;
    }

    /** The live (non-cancelled) redelivery of each of these orders, keyed by the order it redelivers. */
    public Map<UUID, ChainRow> liveRedeliveriesOf(UUID companyId, Collection<UUID> parentIds) {
        Map<UUID, ChainRow> byParent = new HashMap<>();
        if (parentIds.isEmpty()) {
            return byParent;
        }
        jdbc.sql("""
                SELECT id, order_number, status, redelivery_of_order_id
                  FROM tms.transport_order
                 WHERE company_id = :companyId AND redelivery_of_order_id IN (:parentIds)
                   AND status <> 'CANCELLED'
                """)
                .param("companyId", companyId).param("parentIds", parentIds)
                .query((ResultSet rs, int row) -> {
                    ChainRow found = chainRow(rs);
                    byParent.put(found.redeliveryOfOrderId(), found);
                    return found;
                }).list();
        return byParent;
    }

    /** The highest attempt number issued in a chain so far, cancelled attempts included; 0 when none. */
    public int lastAttemptOf(UUID companyId, UUID rootOrderId) {
        Integer last = jdbc.sql("""
                SELECT coalesce(max(redelivery_attempt), 0)
                  FROM tms.transport_order
                 WHERE company_id = :companyId AND root_order_id = :rootOrderId
                """)
                .param("companyId", companyId).param("rootOrderId", rootOrderId)
                .query(Integer.class).single();
        return last == null ? 0 : last;
    }

    private static ChainRow chainRow(ResultSet rs) throws SQLException {
        return new ChainRow(rs.getObject("id", UUID.class), rs.getString("order_number"), rs.getString("status"),
                rs.getObject("redelivery_of_order_id", UUID.class));
    }
}
