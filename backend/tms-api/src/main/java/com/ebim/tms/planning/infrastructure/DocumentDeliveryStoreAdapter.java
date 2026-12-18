package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.application.port.DocumentDeliveryStorePort;
import com.ebim.tms.planning.domain.DocumentDelivery;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link DocumentDeliveryStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class DocumentDeliveryStoreAdapter implements DocumentDeliveryStorePort {

    private final DocumentDeliveryRepository deliveries;

    public DocumentDeliveryStoreAdapter(DocumentDeliveryRepository deliveries) {
        this.deliveries = deliveries;
    }

    @Override
    public List<DocumentDelivery> findByCompanyIdAndTripIdOrderByDocumentTypeAscDocumentNumberAsc(UUID companyId,
            UUID tripId) {
        return deliveries.findByCompanyIdAndTripIdOrderByDocumentTypeAscDocumentNumberAsc(companyId, tripId);
    }

    @Override
    public Optional<DocumentDelivery> findByIdAndCompanyId(UUID id, UUID companyId) {
        return deliveries.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public Optional<DocumentDelivery> findForUpdate(UUID id, UUID companyId) {
        return deliveries.findForUpdate(id, companyId);
    }

    @Override
    public Optional<DocumentDelivery> findForUpdate(UUID companyId, UUID tripId, UUID documentId) {
        return deliveries.findForUpdate(companyId, tripId, documentId);
    }

    @Override
    public DocumentDelivery saveAndFlush(DocumentDelivery entity) {
        return deliveries.saveAndFlush(entity);
    }
}
