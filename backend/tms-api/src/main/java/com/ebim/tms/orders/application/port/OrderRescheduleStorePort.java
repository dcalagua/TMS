package com.ebim.tms.orders.application.port;

import com.ebim.tms.orders.domain.OrderReschedule;
import java.util.List;
import java.util.UUID;

/**
 * Where order reschedules are kept ({@code tms.order_reschedule}). Implemented in {@code infrastructure}
 * over the JPA repository; the method names are the repository's on purpose, so the query each one runs is
 * obvious from the call site.
 */
public interface OrderRescheduleStorePort {

    List<OrderReschedule> findByOrderIdAndCompanyIdOrderByCreatedAtDesc(UUID orderId, UUID companyId);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    OrderReschedule saveAndFlush(OrderReschedule entity);
}
