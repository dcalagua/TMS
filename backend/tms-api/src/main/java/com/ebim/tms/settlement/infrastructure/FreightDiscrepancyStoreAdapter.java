package com.ebim.tms.settlement.infrastructure;

import com.ebim.tms.settlement.application.port.FreightDiscrepancyStorePort;
import com.ebim.tms.settlement.domain.FreightDiscrepancy;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link FreightDiscrepancyStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class FreightDiscrepancyStoreAdapter implements FreightDiscrepancyStorePort {

    private final FreightDiscrepancyRepository discrepancies;

    public FreightDiscrepancyStoreAdapter(FreightDiscrepancyRepository discrepancies) {
        this.discrepancies = discrepancies;
    }

    @Override
    public void deleteByCompanyIdAndCarrierInvoiceId(UUID companyId, UUID carrierInvoiceId) {
        discrepancies.deleteByCompanyIdAndCarrierInvoiceId(companyId, carrierInvoiceId);
    }

    @Override
    public List<FreightDiscrepancy> findByCompanyIdAndCarrierInvoiceIdOrderByCreatedAtAsc(UUID companyId,
            UUID carrierInvoiceId) {
        return discrepancies.findByCompanyIdAndCarrierInvoiceIdOrderByCreatedAtAsc(companyId, carrierInvoiceId);
    }

    @Override
    public Optional<FreightDiscrepancy> findByIdAndCompanyId(UUID id, UUID companyId) {
        return discrepancies.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public FreightDiscrepancy save(FreightDiscrepancy entity) {
        return discrepancies.save(entity);
    }
}
