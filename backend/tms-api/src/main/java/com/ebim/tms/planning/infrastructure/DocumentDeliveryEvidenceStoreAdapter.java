package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.application.port.DocumentDeliveryEvidenceStorePort;
import com.ebim.tms.planning.domain.DocumentDeliveryEvidence;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link DocumentDeliveryEvidenceStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class DocumentDeliveryEvidenceStoreAdapter implements DocumentDeliveryEvidenceStorePort {

    private final DocumentDeliveryEvidenceRepository evidence;

    public DocumentDeliveryEvidenceStoreAdapter(DocumentDeliveryEvidenceRepository evidence) {
        this.evidence = evidence;
    }

    @Override
    public List<DocumentDeliveryEvidence> findByCompanyIdAndDocumentDeliveryIdInOrderByUploadedAtAsc(UUID companyId,
            Collection<UUID> documentDeliveryIds) {
        return evidence.findByCompanyIdAndDocumentDeliveryIdInOrderByUploadedAtAsc(companyId, documentDeliveryIds);
    }

    @Override
    public Optional<DocumentDeliveryEvidence> findByIdAndCompanyIdAndDocumentDeliveryId(UUID id, UUID companyId,
            UUID documentDeliveryId) {
        return evidence.findByIdAndCompanyIdAndDocumentDeliveryId(id, companyId, documentDeliveryId);
    }

    @Override
    public void flush() {
        evidence.flush();
    }

    @Override
    public DocumentDeliveryEvidence save(DocumentDeliveryEvidence entity) {
        return evidence.save(entity);
    }
}
