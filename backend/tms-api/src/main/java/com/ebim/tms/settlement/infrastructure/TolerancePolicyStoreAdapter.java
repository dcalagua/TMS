package com.ebim.tms.settlement.infrastructure;

import com.ebim.tms.settlement.application.port.TolerancePolicyStorePort;
import com.ebim.tms.settlement.domain.TolerancePolicy;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link TolerancePolicyStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class TolerancePolicyStoreAdapter implements TolerancePolicyStorePort {

    private final TolerancePolicyRepository policies;

    public TolerancePolicyStoreAdapter(TolerancePolicyRepository policies) {
        this.policies = policies;
    }

    @Override
    public List<TolerancePolicy> findByCompanyId(UUID companyId) {
        return policies.findByCompanyId(companyId);
    }

    @Override
    public List<TolerancePolicy> findByCompanyIdAndActiveTrue(UUID companyId) {
        return policies.findByCompanyIdAndActiveTrue(companyId);
    }

    @Override
    public Optional<TolerancePolicy> findByCompanyIdAndCarrierIdAndActiveTrue(UUID companyId, UUID carrierId) {
        return policies.findByCompanyIdAndCarrierIdAndActiveTrue(companyId, carrierId);
    }

    @Override
    public Optional<TolerancePolicy> findByCompanyIdAndCarrierIdIsNullAndActiveTrue(UUID companyId) {
        return policies.findByCompanyIdAndCarrierIdIsNullAndActiveTrue(companyId);
    }

    @Override
    public Optional<TolerancePolicy> findByIdAndCompanyId(UUID id, UUID companyId) {
        return policies.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public TolerancePolicy saveAndFlush(TolerancePolicy entity) {
        return policies.saveAndFlush(entity);
    }
}
