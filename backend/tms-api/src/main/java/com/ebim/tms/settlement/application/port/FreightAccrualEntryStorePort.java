package com.ebim.tms.settlement.application.port;

import com.ebim.tms.settlement.domain.AccrualEntryType;
import com.ebim.tms.settlement.domain.AccrualSourceType;
import com.ebim.tms.settlement.domain.FreightAccrualEntry;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Where freight accrual journal entries are kept ({@code tms.freight_accrual_entry}). Implemented in
 * {@code infrastructure} over the JPA repository; the method names are the repository's on purpose, so the
 * query each one runs is obvious from the call site.
 */
public interface FreightAccrualEntryStorePort {

    boolean existsByCompanyIdAndAccrualIdAndEntryTypeAndSourceTypeAndSourceKey(UUID companyId, UUID accrualId,
            AccrualEntryType entryType, AccrualSourceType sourceType, String sourceKey);

    List<FreightAccrualEntry> findByCompanyIdAndAccrualIdOrderByCreatedAtAscIdAsc(UUID companyId,
            UUID accrualId);

    List<FreightAccrualEntry> findByCompanyIdAndPeriodOrderByCreatedAtAscIdAsc(UUID companyId,
            LocalDate period);

    FreightAccrualEntry save(FreightAccrualEntry entity);
}
