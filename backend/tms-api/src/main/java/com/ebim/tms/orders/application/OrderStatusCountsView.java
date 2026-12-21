package com.ebim.tms.orders.application;

import com.ebim.tms.orders.domain.OrderStatus;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.util.Map;

/**
 * The orders matching a filter, per status (workstream E2): every status present, zero included,
 * and their total. The same numbers {@code GET /orders?size=1&status=X} gives as {@code totalElements},
 * in one request instead of one per status.
 */
@DeclaredNullability
public record OrderStatusCountsView(Map<OrderStatus, Long> counts, long total) {

    public OrderStatusCountsView {
        counts = Map.copyOf(counts);
    }
}
