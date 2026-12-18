package com.ebim.tms.orders.application.port;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Where order lines are kept ({@code tms.transport_order_line}). Implemented in {@code infrastructure}
 * over the JPA repository; the method names are the repository's on purpose, so the query each one runs is
 * obvious from the call site.
 */
public interface TransportOrderLineStorePort {

    List<OrderLineCount> countByOrderIds(Collection<UUID> orderIds);

    /**
     * Lines and stacks per order - a Spring Data projection, declared here so the application reads the rows
     * without knowing the repository.
     */
    interface OrderLineCount {
        UUID getOrderId();

        long getLineCount();

        /** Sum of the measured lines' stacks; null when no line of the order carries any. */
        Long getStacks();
    }
}
