package com.ebim.tms.orders.infrastructure;

import com.ebim.tms.shared.reference.CashOnDeliveryLookupPort;
import com.ebim.tms.shared.reference.DeliverySurveyLookupPort;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The orders side of two ports planning asks (ADR-041): the cash-on-delivery terms of an order and the
 * customer's rating of its delivery. Plain translations of {@code orders}' own tables, company-scoped
 * in every statement.
 */
@Component
class CashOnDeliveryLookupAdapter implements CashOnDeliveryLookupPort, DeliverySurveyLookupPort {

    private final OrderCashOnDeliveryStore store;
    private final JdbcClient jdbc;

    CashOnDeliveryLookupAdapter(OrderCashOnDeliveryStore store, JdbcClient jdbc) {
        this.store = store;
        this.jdbc = jdbc;
    }

    @Override
    public Map<UUID, CashOnDeliveryTerms> termsOf(Collection<UUID> orderIds, UUID companyId) {
        Map<UUID, CashOnDeliveryTerms> terms = new LinkedHashMap<>();
        store.findAll(companyId, orderIds).forEach((orderId, row) -> terms.put(orderId,
                new CashOnDeliveryTerms(orderId, row.currency(), row.amount(), row.acceptedMethods())));
        return terms;
    }

    @Override
    public java.util.Optional<CashOnDeliveryTerms> lockTerms(UUID orderId, UUID companyId) {
        return store.findForUpdate(companyId, orderId).map(row -> new CashOnDeliveryTerms(orderId, row.currency(),
                row.amount(), row.acceptedMethods()));
    }

    @Override
    public Map<UUID, Integer> ratingsOf(Collection<UUID> orderIds, UUID companyId) {
        if (orderIds == null || orderIds.isEmpty()) {
            return Map.of();
        }
        List<UUID> wanted = new ArrayList<>(new LinkedHashSet<>(orderIds));
        Map<UUID, Integer> ratings = new LinkedHashMap<>();
        for (int from = 0; from < wanted.size(); from += OrderCashOnDeliveryStore.MAX_ORDERS) {
            List<UUID> chunk = wanted.subList(from, Math.min(wanted.size(), from + OrderCashOnDeliveryStore.MAX_ORDERS));
            jdbc.sql("""
                    SELECT order_id, rating
                      FROM tms.delivery_survey
                     WHERE company_id = :companyId AND order_id = ANY (ARRAY[:orderIds]::uuid[])
                    """)
                    .param("companyId", companyId)
                    .param("orderIds", chunk)
                    .query((rs, n) -> Map.entry(rs.getObject("order_id", UUID.class), rs.getInt("rating")))
                    .list()
                    .forEach(entry -> ratings.put(entry.getKey(), entry.getValue()));
        }
        return ratings;
    }
}
