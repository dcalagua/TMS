package com.ebim.tms.settlement.infrastructure;

import com.ebim.tms.settlement.application.port.FreightAccrualEntryStorePort;
import com.ebim.tms.settlement.domain.AccrualEntryType;
import com.ebim.tms.settlement.domain.AccrualSourceType;
import com.ebim.tms.settlement.domain.FreightAccrualEntry;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link FreightAccrualEntryStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class FreightAccrualEntryStoreAdapter implements FreightAccrualEntryStorePort {

    private final FreightAccrualEntryRepository entries;

    public FreightAccrualEntryStoreAdapter(FreightAccrualEntryRepository entries) {
        this.entries = entries;
    }

    @Override
    public boolean existsByCompanyIdAndAccrualIdAndEntryTypeAndSourceTypeAndSourceKey(UUID companyId, UUID accrualId,
            AccrualEntryType entryType, AccrualSourceType sourceType, String sourceKey) {
        return entries.existsByCompanyIdAndAccrualIdAndEntryTypeAndSourceTypeAndSourceKey(companyId, accrualId,
                entryType, sourceType, sourceKey);
    }

    @Override
    public List<FreightAccrualEntry> findByCompanyIdAndAccrualIdOrderByCreatedAtAscIdAsc(UUID companyId,
            UUID accrualId) {
        return entries.findByCompanyIdAndAccrualIdOrderByCreatedAtAscIdAsc(companyId, accrualId);
    }

    @Override
    public List<FreightAccrualEntry> findByCompanyIdAndPeriodOrderByCreatedAtAscIdAsc(UUID companyId,
            LocalDate period) {
        return entries.findByCompanyIdAndPeriodOrderByCreatedAtAscIdAsc(companyId, period);
    }

    @Override
    public FreightAccrualEntry save(FreightAccrualEntry entity) {
        return entries.save(entity);
    }
}
