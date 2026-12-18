package com.ebim.tms.settlement.infrastructure;

import com.ebim.tms.settlement.application.port.PayableExportStorePort;
import com.ebim.tms.settlement.domain.PayableExport;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link PayableExportStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class PayableExportStoreAdapter implements PayableExportStorePort {

    private final PayableExportRepository exports;

    public PayableExportStoreAdapter(PayableExportRepository exports) {
        this.exports = exports;
    }

    @Override
    public Optional<PayableExport> findByCompanyIdAndCarrierInvoiceId(UUID companyId, UUID carrierInvoiceId) {
        return exports.findByCompanyIdAndCarrierInvoiceId(companyId, carrierInvoiceId);
    }

    @Override
    public PayableExport save(PayableExport entity) {
        return exports.save(entity);
    }
}
