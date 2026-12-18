package com.ebim.tms.orders.application.port;

import com.ebim.tms.orders.domain.OrderType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where order types are kept ({@code tms.order_type}). Implemented in {@code infrastructure} over the JPA
 * repository; the method names are the repository's on purpose, so the query each one runs is obvious from
 * the call site.
 */
public interface OrderTypeStorePort {

    boolean existsByCompanyIdAndCode(UUID companyId, String code);

    boolean existsByCompanyIdAndCodeAndIdNot(UUID companyId, String code, UUID id);

    Optional<OrderType> findByCompanyIdAndCode(UUID companyId, String code);

    List<OrderType> findByCompanyIdAndIdIn(UUID companyId, Collection<UUID> ids);

    List<OrderType> findByCompanyIdOrderByCodeAsc(UUID companyId);

    Optional<OrderType> findByIdAndCompanyId(UUID id, UUID companyId);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    OrderType saveAndFlush(OrderType entity);
}
