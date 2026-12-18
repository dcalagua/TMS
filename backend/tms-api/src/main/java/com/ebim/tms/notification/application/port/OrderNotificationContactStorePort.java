package com.ebim.tms.notification.application.port;

import com.ebim.tms.notification.domain.OrderNotificationContact;
import java.util.Optional;
import java.util.UUID;

/**
 * Where an order's notification contact are kept. Implemented in {@code infrastructure} over the JPA
 * repository; the method names are the repository's on purpose, so the query each one runs is obvious from
 * the call site.
 */
public interface OrderNotificationContactStorePort {

    Optional<OrderNotificationContact> findByOrderIdAndCompanyId(UUID orderId, UUID companyId);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    OrderNotificationContact saveAndFlush(OrderNotificationContact entity);
}
