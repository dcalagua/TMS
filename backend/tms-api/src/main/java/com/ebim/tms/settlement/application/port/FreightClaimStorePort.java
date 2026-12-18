package com.ebim.tms.settlement.application.port;

import com.ebim.tms.settlement.domain.ClaimStatus;
import com.ebim.tms.settlement.domain.ClaimType;
import com.ebim.tms.settlement.domain.FreightClaim;
import com.ebim.tms.settlement.domain.RecoveryMethod;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where freight claims are kept ({@code tms.freight_claim}). Implemented in {@code infrastructure} over
 * the JPA repository; the method names are the repository's on purpose, so the query each one runs is
 * obvious from the call site.
 */
public interface FreightClaimStorePort {

    /**
     * Accepted claims of one carrier in one currency that are recovered on the invoice and not yet
     * filed - the candidates for a penalty line.
     */
    List<FreightClaim> findByCompanyIdAndCarrierIdAndCurrencyAndRecoveryMethodAndStatusInOrderByDecidedAtAsc(
            UUID companyId, UUID carrierId, String currency, RecoveryMethod recoveryMethod,
            Collection<ClaimStatus> statuses);

    /** The claims opened from these exceptions - the incident centre's "already claimed" column. */
    List<FreightClaim> findByCompanyIdAndTripExceptionIdIn(UUID companyId, Collection<UUID> tripExceptionIds);

    /** The claims of one trip, newest first - the trip workspace and the "already claimed?" hint. */
    List<FreightClaim> findByCompanyIdAndTripIdOrderByOpenedAtDesc(UUID companyId, UUID tripId);

    Optional<FreightClaim> findByIdAndCompanyId(UUID id, UUID companyId);

    /** Every transition locks the row: two people deciding the same claim decide it once. */
    Optional<FreightClaim> findByIdAndCompanyIdForUpdate(UUID id, UUID companyId);

    /** Installation-wide, like the shipment number (V19); formatted RC-000001 by the service. */
    long nextClaimNumberValue();

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    FreightClaim saveAndFlush(FreightClaim entity);

    /**
     * What a search over the company's claims is narrowed by; every part is optional. The instants are already
     * resolved in the company's zone; {@code claimNumberContains} is plain text, matched without regard to case.
     */
    record Criteria(Collection<ClaimStatus> statuses, UUID carrierId, ClaimType claimType, UUID tripId,
            OffsetDateTime openedFrom, OffsetDateTime openedBefore, String claimNumberContains) {
    }

    /** One page of the company's claims that match, in the order given. */
    PageResponse<FreightClaim> findPage(UUID companyId, Criteria criteria, List<SortTerm> order, int page,
            int size);

    /** The first {@code limit} claims that match, in the order given - no count. */
    List<FreightClaim> findFirst(UUID companyId, Criteria criteria, List<SortTerm> order, int limit);
}
