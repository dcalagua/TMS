package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.application.port.DocumentDeliveryEventStorePort;
import com.ebim.tms.planning.domain.DocumentDeliveryEvent;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link DocumentDeliveryEventStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class DocumentDeliveryEventStoreAdapter implements DocumentDeliveryEventStorePort {

    private final DocumentDeliveryEventRepository events;

    public DocumentDeliveryEventStoreAdapter(DocumentDeliveryEventRepository events) {
        this.events = events;
    }

    @Override
    public Optional<DocumentDeliveryEvent> findByCompanyIdAndActorIdAndIdempotencyKey(UUID companyId, UUID actorId,
            String idempotencyKey) {
        return events.findByCompanyIdAndActorIdAndIdempotencyKey(companyId, actorId, idempotencyKey);
    }

    @Override
    public List<DocumentDeliveryEvent> findByCompanyIdAndDocumentDeliveryIdOrderByRecordedAtAsc(UUID companyId,
            UUID documentDeliveryId) {
        return events.findByCompanyIdAndDocumentDeliveryIdOrderByRecordedAtAsc(companyId, documentDeliveryId);
    }

    @Override
    public DocumentDeliveryEvent saveAndFlush(DocumentDeliveryEvent entity) {
        return events.saveAndFlush(entity);
    }
}
