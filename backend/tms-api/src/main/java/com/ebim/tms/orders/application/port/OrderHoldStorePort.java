package com.ebim.tms.orders.application.port;

import com.ebim.tms.orders.domain.HoldType;
import com.ebim.tms.orders.domain.OrderHold;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where order holds are kept ({@code tms.order_hold}). Implemented in {@code infrastructure} over the JPA
 * repository; the method names are the repository's on purpose, so the query each one runs is obvious from
 * the call site.
 */
public interface OrderHoldStorePort {

    boolean existsActiveBlocking(UUID orderId, UUID companyId);

    /**  A row per active blocking hold: its order and type - what dispatch and the Control Tower need. */
    List<ActiveBlockingHold> findActiveBlocking(Collection<UUID> orderIds, UUID companyId);

    /**  Every active hold of a page of orders, in one query - the board never asks per row. */
    List<OrderHold> findActiveForOrders(Collection<UUID> orderIds, UUID companyId);

    /**  The oldest active hold of one order with this reason code, blocking or not - ALREADY_HELD (V61). */
    List<OrderHold> findActiveWithReasonCode(UUID orderId, String reasonCode, UUID companyId);

    Optional<OrderHold> findByIdAndOrderIdAndCompanyId(UUID id, UUID orderId, UUID companyId);

    List<OrderHold> findByOrderIdAndCompanyIdOrderByCreatedAtDesc(UUID orderId, UUID companyId);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    OrderHold saveAndFlush(OrderHold entity);

    /** A row per active blocking hold: its order and type - a Spring Data projection, declared here. */
    interface ActiveBlockingHold {
        UUID getOrderId();

        HoldType getHoldType();
    }
}
