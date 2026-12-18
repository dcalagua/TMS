package com.ebim.tms.settlement.application.port;

import com.ebim.tms.settlement.domain.FreightClaimLine;
import java.util.List;
import java.util.UUID;

/**
 * Where freight claims' lines are kept ({@code tms.freight_claim_line}). Implemented in {@code
 * infrastructure} over the JPA repository; the method names are the repository's on purpose, so the query
 * each one runs is obvious from the call site.
 */
public interface FreightClaimLineStorePort {

    /** The first half of a rewrite; the caller flushes before inserting the new lines. */
    int deleteAllOfClaim(UUID companyId, UUID claimId);

    List<FreightClaimLine> findByCompanyIdAndFreightClaimIdOrderByLineNumberAsc(UUID companyId,
            UUID freightClaimId);

    void flush();

    List<FreightClaimLine> saveAllAndFlush(Iterable<FreightClaimLine> entities);
}
