package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.application.port.DeliveryEvidenceStorePort;
import com.ebim.tms.planning.domain.DeliveryEvidence;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link DeliveryEvidenceStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class DeliveryEvidenceStoreAdapter implements DeliveryEvidenceStorePort {

    private final DeliveryEvidenceRepository evidence;

    public DeliveryEvidenceStoreAdapter(DeliveryEvidenceRepository evidence) {
        this.evidence = evidence;
    }

    @Override
    public List<DeliveryEvidence> findByCompanyIdAndOrderDeliveryIdInOrderByUploadedAtAsc(UUID companyId,
            Collection<UUID> orderDeliveryIds) {
        return evidence.findByCompanyIdAndOrderDeliveryIdInOrderByUploadedAtAsc(companyId, orderDeliveryIds);
    }

    @Override
    public Optional<DeliveryEvidence> findByIdAndCompanyId(UUID id, UUID companyId) {
        return evidence.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public DeliveryEvidence saveAndFlush(DeliveryEvidence entity) {
        return evidence.saveAndFlush(entity);
    }
}
