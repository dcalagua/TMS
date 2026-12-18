package com.ebim.tms.notification.application.port;

import com.ebim.tms.notification.domain.CustomerNotification;
import com.ebim.tms.notification.domain.CustomerNotificationStatus;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.notification.CustomerNoticeType;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Where messages to final customers are kept ({@code tms.customer_notification}). Implemented in {@code
 * infrastructure} over the JPA repository; the method names are the repository's on purpose, so the query
 * each one runs is obvious from the call site.
 */
public interface CustomerNotificationStorePort {

    Optional<CustomerNotification> findByIdAndCompanyId(UUID id, UUID companyId);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    CustomerNotification saveAndFlush(CustomerNotification entity);

    /**
     * What a list of the company's customer messages is narrowed by; every part is optional. The instants
     * are already resolved in the company's time zone by the caller.
     */
    record Criteria(CustomerNotificationStatus status, CustomerNoticeType eventType, UUID orderId,
            OffsetDateTime createdFrom, OffsetDateTime createdBefore) {
    }

    /** One page of the company's customer messages that match, in the order given. */
    PageResponse<CustomerNotification> findPage(UUID companyId, Criteria criteria, List<SortTerm> order, int page,
            int size);

    /** How many of the company's messages are in each status, created since {@code since}. */
    Map<CustomerNotificationStatus, Long> countByStatusSince(UUID companyId, OffsetDateTime since);
}
