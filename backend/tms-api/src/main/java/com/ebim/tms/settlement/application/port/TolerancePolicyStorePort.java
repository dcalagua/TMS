package com.ebim.tms.settlement.application.port;

import com.ebim.tms.settlement.domain.TolerancePolicy;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where freight-match tolerance policies are kept ({@code tms.tolerance_policy}). Implemented in {@code
 * infrastructure} over the JPA repository; the method names are the repository's on purpose, so the query
 * each one runs is obvious from the call site.
 */
public interface TolerancePolicyStorePort {

    /** Every policy of the company, retired ones included - the screen's "show history". */
    List<TolerancePolicy> findByCompanyId(UUID companyId);

    List<TolerancePolicy> findByCompanyIdAndActiveTrue(UUID companyId);

    Optional<TolerancePolicy> findByCompanyIdAndCarrierIdAndActiveTrue(UUID companyId, UUID carrierId);

    /** The company-wide default: the row with no carrier. */
    Optional<TolerancePolicy> findByCompanyIdAndCarrierIdIsNullAndActiveTrue(UUID companyId);

    Optional<TolerancePolicy> findByIdAndCompanyId(UUID id, UUID companyId);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    TolerancePolicy saveAndFlush(TolerancePolicy entity);
}
