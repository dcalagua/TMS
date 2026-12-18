package com.ebim.tms.settlement.infrastructure;

import com.ebim.tms.settlement.application.port.FreightClaimLineStorePort;
import com.ebim.tms.settlement.domain.FreightClaimLine;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link FreightClaimLineStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class FreightClaimLineStoreAdapter implements FreightClaimLineStorePort {

    private final FreightClaimLineRepository lines;

    public FreightClaimLineStoreAdapter(FreightClaimLineRepository lines) {
        this.lines = lines;
    }

    @Override
    public int deleteAllOfClaim(UUID companyId, UUID claimId) {
        return lines.deleteAllOfClaim(companyId, claimId);
    }

    @Override
    public List<FreightClaimLine> findByCompanyIdAndFreightClaimIdOrderByLineNumberAsc(UUID companyId,
            UUID freightClaimId) {
        return lines.findByCompanyIdAndFreightClaimIdOrderByLineNumberAsc(companyId, freightClaimId);
    }

    @Override
    public void flush() {
        lines.flush();
    }

    @Override
    public List<FreightClaimLine> saveAllAndFlush(Iterable<FreightClaimLine> entities) {
        return lines.saveAllAndFlush(entities);
    }
}
