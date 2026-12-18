package com.ebim.tms.settlement.application.port;

import com.ebim.tms.settlement.domain.SettlementApproval;
import java.util.List;
import java.util.UUID;

/**
 * Where settlement approval decisions are kept ({@code tms.settlement_approval}). Implemented in {@code
 * infrastructure} over the JPA repository; the method names are the repository's on purpose, so the query
 * each one runs is obvious from the call site.
 */
public interface SettlementApprovalStorePort {

    List<SettlementApproval> findByCompanyIdAndCarrierInvoiceIdOrderByDecidedAtAsc(UUID companyId,
            UUID carrierInvoiceId);

    SettlementApproval save(SettlementApproval entity);
}
