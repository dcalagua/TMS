package com.ebim.tms.notification.application.port;

import com.ebim.tms.notification.domain.CustomerNotificationPolicy;
import com.ebim.tms.shared.notification.CustomerNoticeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where each company's customer-notification policies are kept ({@code tms.customer_notification_policy}).
 * Implemented in {@code infrastructure} over the JPA repository; the method names are the repository's on
 * purpose, so the query each one runs is obvious from the call site.
 */
public interface CustomerNotificationPolicyStorePort {

    List<CustomerNotificationPolicy> findByCompanyId(UUID companyId);

    Optional<CustomerNotificationPolicy> findByCompanyIdAndEventType(UUID companyId, CustomerNoticeType eventType);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    CustomerNotificationPolicy saveAndFlush(CustomerNotificationPolicy entity);
}
