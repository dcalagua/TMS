package com.ebim.tms.settlement.infrastructure;

import com.ebim.tms.settlement.application.port.FreightMatchStorePort;
import com.ebim.tms.settlement.domain.FreightMatch;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link FreightMatchStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class FreightMatchStoreAdapter implements FreightMatchStorePort {

    private final FreightMatchRepository matches;

    public FreightMatchStoreAdapter(FreightMatchRepository matches) {
        this.matches = matches;
    }

    @Override
    public Optional<FreightMatch> findByCompanyIdAndCarrierInvoiceId(UUID companyId, UUID carrierInvoiceId) {
        return matches.findByCompanyIdAndCarrierInvoiceId(companyId, carrierInvoiceId);
    }

    @Override
    public List<FreightMatch> findByCompanyIdAndCarrierInvoiceIdIn(UUID companyId, Collection<UUID> invoiceIds) {
        return matches.findByCompanyIdAndCarrierInvoiceIdIn(companyId, invoiceIds);
    }

    @Override
    public FreightMatch save(FreightMatch entity) {
        return matches.save(entity);
    }
}
