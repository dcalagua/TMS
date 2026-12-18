package com.ebim.tms.settlement.infrastructure;

import com.ebim.tms.settlement.application.port.SettlementApprovalStorePort;
import com.ebim.tms.settlement.domain.SettlementApproval;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link SettlementApprovalStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class SettlementApprovalStoreAdapter implements SettlementApprovalStorePort {

    private final SettlementApprovalRepository approvals;

    public SettlementApprovalStoreAdapter(SettlementApprovalRepository approvals) {
        this.approvals = approvals;
    }

    @Override
    public List<SettlementApproval> findByCompanyIdAndCarrierInvoiceIdOrderByDecidedAtAsc(UUID companyId,
            UUID carrierInvoiceId) {
        return approvals.findByCompanyIdAndCarrierInvoiceIdOrderByDecidedAtAsc(companyId, carrierInvoiceId);
    }

    @Override
    public SettlementApproval save(SettlementApproval entity) {
        return approvals.save(entity);
    }
}
