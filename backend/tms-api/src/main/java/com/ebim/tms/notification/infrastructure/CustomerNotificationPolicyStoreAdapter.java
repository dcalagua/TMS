package com.ebim.tms.notification.infrastructure;

import com.ebim.tms.notification.application.port.CustomerNotificationPolicyStorePort;
import com.ebim.tms.notification.domain.CustomerNotificationPolicy;
import com.ebim.tms.shared.notification.CustomerNoticeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link CustomerNotificationPolicyStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class CustomerNotificationPolicyStoreAdapter implements CustomerNotificationPolicyStorePort {

    private final CustomerNotificationPolicyRepository policies;

    public CustomerNotificationPolicyStoreAdapter(CustomerNotificationPolicyRepository policies) {
        this.policies = policies;
    }

    @Override
    public List<CustomerNotificationPolicy> findByCompanyId(UUID companyId) {
        return policies.findByCompanyId(companyId);
    }

    @Override
    public Optional<CustomerNotificationPolicy> findByCompanyIdAndEventType(UUID companyId,
            CustomerNoticeType eventType) {
        return policies.findByCompanyIdAndEventType(companyId, eventType);
    }

    @Override
    public CustomerNotificationPolicy saveAndFlush(CustomerNotificationPolicy entity) {
        return policies.saveAndFlush(entity);
    }
}
