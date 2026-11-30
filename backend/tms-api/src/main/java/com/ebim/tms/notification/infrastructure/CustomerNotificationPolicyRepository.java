package com.ebim.tms.notification.infrastructure;

import com.ebim.tms.notification.domain.CustomerNotificationPolicy;
import com.ebim.tms.shared.notification.CustomerNoticeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Company-scoped persistence for {@link CustomerNotificationPolicy} (V80). Every finder names the company. */
public interface CustomerNotificationPolicyRepository extends JpaRepository<CustomerNotificationPolicy, UUID> {

    List<CustomerNotificationPolicy> findByCompanyId(UUID companyId);

    Optional<CustomerNotificationPolicy> findByCompanyIdAndEventType(UUID companyId, CustomerNoticeType eventType);
}
