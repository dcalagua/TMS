package com.ebim.tms.settlement.application.port;

import com.ebim.tms.settlement.domain.FreightClaimEvidence;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where freight claims' evidence records are kept ({@code tms.freight_claim_evidence}). Implemented in
 * {@code infrastructure} over the JPA repository; the method names are the repository's on purpose, so the
 * query each one runs is obvious from the call site.
 */
public interface FreightClaimEvidenceStorePort {

    List<FreightClaimEvidence> findByCompanyIdAndFreightClaimIdOrderByCreatedAtAsc(UUID companyId,
            UUID freightClaimId);

    Optional<FreightClaimEvidence> findByIdAndCompanyId(UUID id, UUID companyId);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    FreightClaimEvidence saveAndFlush(FreightClaimEvidence entity);
}
