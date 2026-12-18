package com.ebim.tms.settlement.infrastructure;

import com.ebim.tms.settlement.application.port.GlAccountMappingStorePort;
import com.ebim.tms.settlement.domain.GlAccountMapping;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link GlAccountMappingStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class GlAccountMappingStoreAdapter implements GlAccountMappingStorePort {

    private final GlAccountMappingRepository mappings;

    public GlAccountMappingStoreAdapter(GlAccountMappingRepository mappings) {
        this.mappings = mappings;
    }

    @Override
    public List<GlAccountMapping> findByCompanyIdAndActiveTrue(UUID companyId) {
        return mappings.findByCompanyIdAndActiveTrue(companyId);
    }

    @Override
    public List<GlAccountMapping> findByCompanyIdOrderByConceptAscScopeTypeAscCreatedAtAsc(UUID companyId) {
        return mappings.findByCompanyIdOrderByConceptAscScopeTypeAscCreatedAtAsc(companyId);
    }

    @Override
    public Optional<GlAccountMapping> findByIdAndCompanyId(UUID id, UUID companyId) {
        return mappings.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public GlAccountMapping saveAndFlush(GlAccountMapping entity) {
        return mappings.saveAndFlush(entity);
    }
}
