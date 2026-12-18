package com.ebim.tms.settlement.application.port;

import com.ebim.tms.settlement.domain.PayableExport;
import java.util.Optional;
import java.util.UUID;

/**
 * Where payable exports are kept ({@code tms.payable_export}). Implemented in {@code infrastructure} over
 * the JPA repository; the method names are the repository's on purpose, so the query each one runs is
 * obvious from the call site.
 */
public interface PayableExportStorePort {

    Optional<PayableExport> findByCompanyIdAndCarrierInvoiceId(UUID companyId, UUID carrierInvoiceId);

    PayableExport save(PayableExport entity);
}
