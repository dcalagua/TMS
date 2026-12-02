package com.ebim.tms.orders.infrastructure;

import com.ebim.tms.shared.reference.CashPaymentMethod;
import java.math.BigDecimal;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * {@code tms.order_cash_on_delivery} (V93, ADR-041) in plain SQL: a {@code text[]} column and an
 * upsert are clearer here than through an entity. Every statement names the company; RLS narrows it
 * again (ADR-005) and, for a carrier session, to the orders of its own trips.
 */
@Repository
public class OrderCashOnDeliveryStore {

    /** A batch bound to one statement; a report never asks for more orders than a range of trips holds. */
    static final int MAX_ORDERS = 5000;

    private final JdbcClient jdbc;

    public OrderCashOnDeliveryStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** One order's terms as stored. */
    public record Row(UUID id, UUID orderId, String currency, BigDecimal amount, List<CashPaymentMethod> acceptedMethods,
            String source, String notes, long version, OffsetDateTime updatedAt, UUID updatedBy) {
    }

    public Optional<Row> find(UUID companyId, UUID orderId) {
        return jdbc.sql("""
                SELECT id, order_id, currency, amount, accepted_methods, source, notes, version, updated_at, updated_by
                  FROM tms.order_cash_on_delivery
                 WHERE company_id = :companyId AND order_id = :orderId
                """)
                .param("companyId", companyId)
                .param("orderId", orderId)
                .query((rs, n) -> map(rs))
                .optional();
    }

    /** {@link #find}, locking the row to the end of the transaction (V98, E13). */
    public Optional<Row> findForUpdate(UUID companyId, UUID orderId) {
        return jdbc.sql("""
                SELECT id, order_id, currency, amount, accepted_methods, source, notes, version, updated_at, updated_by
                  FROM tms.order_cash_on_delivery
                 WHERE company_id = :companyId AND order_id = :orderId
                   FOR UPDATE
                """)
                .param("companyId", companyId)
                .param("orderId", orderId)
                .query((rs, n) -> map(rs))
                .optional();
    }

    public Map<UUID, Row> findAll(UUID companyId, Collection<UUID> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) {
            return Map.of();
        }
        List<UUID> wanted = new ArrayList<>(new LinkedHashSet<>(orderIds));
        Map<UUID, Row> found = new LinkedHashMap<>();
        for (int from = 0; from < wanted.size(); from += MAX_ORDERS) {
            List<UUID> chunk = wanted.subList(from, Math.min(wanted.size(), from + MAX_ORDERS));
            jdbc.sql("""
                    SELECT id, order_id, currency, amount, accepted_methods, source, notes, version, updated_at, updated_by
                      FROM tms.order_cash_on_delivery
                     WHERE company_id = :companyId AND order_id = ANY (ARRAY[:orderIds]::uuid[])
                    """)
                    .param("companyId", companyId)
                    .param("orderIds", chunk)
                    .query((rs, n) -> map(rs))
                    .list()
                    .forEach(row -> found.put(row.orderId(), row));
        }
        return found;
    }

    /** Insert or replace the order's terms; the version moves on every replacement. */
    public Row upsert(UUID companyId, UUID orderId, String currency, BigDecimal amount,
            List<CashPaymentMethod> methods, String source, String notes, UUID actor) {
        String joined = methods.stream().map(Enum::name).collect(Collectors.joining(","));
        return jdbc.sql("""
                INSERT INTO tms.order_cash_on_delivery
                       (company_id, order_id, currency, amount, accepted_methods, source, notes, created_by, updated_by)
                VALUES (:companyId, :orderId, :currency, :amount, string_to_array(:methods, ','), :source, :notes,
                        :actor, :actor)
                ON CONFLICT (company_id, order_id) DO UPDATE
                   SET currency = EXCLUDED.currency,
                       amount = EXCLUDED.amount,
                       accepted_methods = EXCLUDED.accepted_methods,
                       source = EXCLUDED.source,
                       notes = EXCLUDED.notes,
                       updated_by = EXCLUDED.updated_by,
                       updated_at = now(),
                       version = tms.order_cash_on_delivery.version + 1
                RETURNING id, order_id, currency, amount, accepted_methods, source, notes, version, updated_at, updated_by
                """)
                .param("companyId", companyId)
                .param("orderId", orderId)
                .param("currency", currency)
                .param("amount", amount)
                .param("methods", joined)
                .param("source", source)
                .param("notes", notes)
                .param("actor", actor)
                .query((rs, n) -> map(rs))
                .single();
    }

    /** @return whether there was something to remove */
    public boolean delete(UUID companyId, UUID orderId) {
        return jdbc.sql("DELETE FROM tms.order_cash_on_delivery WHERE company_id = :companyId AND order_id = :orderId")
                .param("companyId", companyId)
                .param("orderId", orderId)
                .update() > 0;
    }

    private static Row map(ResultSet rs) throws SQLException {
        Array array = rs.getArray("accepted_methods");
        List<CashPaymentMethod> methods = new ArrayList<>();
        if (array != null) {
            for (Object value : (Object[]) array.getArray()) {
                methods.add(CashPaymentMethod.valueOf(value.toString()));
            }
        }
        return new Row(rs.getObject("id", UUID.class), rs.getObject("order_id", UUID.class),
                rs.getString("currency"), rs.getBigDecimal("amount"), methods, rs.getString("source"),
                rs.getString("notes"), rs.getLong("version"), rs.getObject("updated_at", OffsetDateTime.class),
                rs.getObject("updated_by", UUID.class));
    }
}
