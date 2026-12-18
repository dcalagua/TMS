package com.ebim.tms.settlement.infrastructure;

import com.ebim.tms.settlement.application.port.FreightClaimEvidenceStorePort;
import com.ebim.tms.settlement.domain.FreightClaimEvidence;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link FreightClaimEvidenceStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class FreightClaimEvidenceStoreAdapter implements FreightClaimEvidenceStorePort {

    private final FreightClaimEvidenceRepository evidence;

    public FreightClaimEvidenceStoreAdapter(FreightClaimEvidenceRepository evidence) {
        this.evidence = evidence;
    }

    @Override
    public List<FreightClaimEvidence> findByCompanyIdAndFreightClaimIdOrderByCreatedAtAsc(UUID companyId,
            UUID freightClaimId) {
        return evidence.findByCompanyIdAndFreightClaimIdOrderByCreatedAtAsc(companyId, freightClaimId);
    }

    @Override
    public Optional<FreightClaimEvidence> findByIdAndCompanyId(UUID id, UUID companyId) {
        return evidence.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public FreightClaimEvidence saveAndFlush(FreightClaimEvidence entity) {
        return evidence.saveAndFlush(entity);
    }
}
