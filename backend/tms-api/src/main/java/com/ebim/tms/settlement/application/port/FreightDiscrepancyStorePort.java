package com.ebim.tms.settlement.application.port;

import com.ebim.tms.settlement.domain.FreightDiscrepancy;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where freight discrepancies are kept ({@code tms.freight_discrepancy}). Implemented in {@code
 * infrastructure} over the JPA repository; the method names are the repository's on purpose, so the query
 * each one runs is obvious from the call site.
 */
public interface FreightDiscrepancyStorePort {

    void deleteByCompanyIdAndCarrierInvoiceId(UUID companyId, UUID carrierInvoiceId);

    List<FreightDiscrepancy> findByCompanyIdAndCarrierInvoiceIdOrderByCreatedAtAsc(UUID companyId,
            UUID carrierInvoiceId);

    Optional<FreightDiscrepancy> findByIdAndCompanyId(UUID id, UUID companyId);

    FreightDiscrepancy save(FreightDiscrepancy entity);
}
