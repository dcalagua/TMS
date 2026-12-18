package com.ebim.tms.fleet.infrastructure;

import com.ebim.tms.fleet.application.port.FleetDocumentPolicyStorePort;
import com.ebim.tms.fleet.domain.FleetDocumentPolicy;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link FleetDocumentPolicyStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class FleetDocumentPolicyStoreAdapter implements FleetDocumentPolicyStorePort {

    private final FleetDocumentPolicyRepository policies;

    public FleetDocumentPolicyStoreAdapter(FleetDocumentPolicyRepository policies) {
        this.policies = policies;
    }

    @Override
    public List<FleetDocumentPolicy> findByCompanyId(UUID companyId) {
        return policies.findByCompanyId(companyId);
    }

    @Override
    public FleetDocumentPolicy save(FleetDocumentPolicy entity) {
        return policies.save(entity);
    }
}
