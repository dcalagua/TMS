package com.ebim.tms.orders.application;

import com.ebim.tms.orders.application.port.OrderAttemptsQueriesPort;
import com.ebim.tms.orders.domain.OrderStatus;
import com.ebim.tms.orders.domain.RescheduleReason;
import com.ebim.tms.orders.domain.TransportOrder;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Assembles {@link OrderAttempts} for a page of orders in three batched queries (V95, ADR-043): the
 * reschedule summaries, the parents the page's redeliveries point at, and the live redeliveries of the
 * page's orders. Used by the order list and detail and by the scheduling board.
 */
@Component
public class OrderAttemptsReader {

    private final OrderAttemptsQueriesPort queries;

    public OrderAttemptsReader(OrderAttemptsQueriesPort queries) {
        this.queries = queries;
    }

    public OrderAttempts of(UUID companyId, TransportOrder order) {
        return of(companyId, List.of(order)).getOrDefault(order.id(), OrderAttempts.NONE);
    }

    /** Every order of {@code orders} is present in the answer; an order with nothing to say reads NONE. */
    public Map<UUID, OrderAttempts> of(UUID companyId, Collection<TransportOrder> orders) {
        Map<UUID, OrderAttempts> byOrder = new HashMap<>();
        if (orders.isEmpty()) {
            return byOrder;
        }
        Set<UUID> ids = orders.stream().map(TransportOrder::id).collect(Collectors.toSet());
        Map<UUID, OrderAttemptsQueriesPort.RescheduleRow> reschedules = queries.reschedules(companyId, ids);
        Set<UUID> parentIds = orders.stream().map(TransportOrder::redeliveryOfOrderId)
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Map<UUID, OrderAttemptsQueriesPort.ChainRow> parents = queries.byIds(companyId, parentIds);
        Map<UUID, OrderAttemptsQueriesPort.ChainRow> children = queries.liveRedeliveriesOf(companyId, ids);

        for (TransportOrder order : orders) {
            OrderAttemptsQueriesPort.RescheduleRow reschedule = reschedules.get(order.id());
            OrderAttemptsQueriesPort.ChainRow parent = order.redeliveryOfOrderId() == null ? null
                    : parents.get(order.redeliveryOfOrderId());
            OrderAttemptsQueriesPort.ChainRow child = children.get(order.id());
            byOrder.put(order.id(), new OrderAttempts(
                    reschedule == null ? 0 : reschedule.count(),
                    reschedule == null ? null : new OrderAttempts.RescheduleSummary(reschedule.fromServiceDate(),
                            reschedule.toServiceDate(), RescheduleReason.valueOf(reschedule.reasonCode()),
                            reschedule.createdAt()),
                    link(parent), order.rootOrderId(), order.redeliveryAttempt(), link(child)));
        }
        return byOrder;
    }

    private static OrderAttempts.OrderLink link(OrderAttemptsQueriesPort.ChainRow row) {
        return row == null ? null : new OrderAttempts.OrderLink(row.id(), row.orderNumber(),
                OrderStatus.valueOf(row.status()));
    }
}
