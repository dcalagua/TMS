package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.application.port.PortalActionReceiptStorePort;
import com.ebim.tms.planning.domain.PortalActionReceipt;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link PortalActionReceiptStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class AdapteralActionReceiptStoreAdapter implements PortalActionReceiptStorePort {

    private final PortalActionReceiptRepository receipts;

    public AdapteralActionReceiptStoreAdapter(PortalActionReceiptRepository receipts) {
        this.receipts = receipts;
    }

    @Override
    public Optional<PortalActionReceipt> findByCompanyIdAndAppUserIdAndIdempotencyKey(UUID companyId, UUID appUserId,
            String idempotencyKey) {
        return receipts.findByCompanyIdAndAppUserIdAndIdempotencyKey(companyId, appUserId, idempotencyKey);
    }

    @Override
    public PortalActionReceipt saveAndFlush(PortalActionReceipt entity) {
        return receipts.saveAndFlush(entity);
    }
}
