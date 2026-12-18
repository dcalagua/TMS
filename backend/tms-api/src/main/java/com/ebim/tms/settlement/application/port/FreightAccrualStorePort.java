package com.ebim.tms.settlement.application.port;

import com.ebim.tms.settlement.domain.AccrualStatus;
import com.ebim.tms.settlement.domain.FreightAccrual;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where freight accruals are kept ({@code tms.freight_accrual}). Implemented in {@code infrastructure}
 * over the JPA repository; the method names are the repository's on purpose, so the query each one runs is
 * obvious from the call site.
 */
public interface FreightAccrualStorePort {

    /**
     * Claims a batch of open accruals for the sweep's adjustment pass. {@code SKIP LOCKED}: a second
     * node, or a person approving an invoice on one of them, is passed over rather than waited for,
     * and picked up by the next pass. Keyset on id so one pass walks every open accrual once.
     */
    List<FreightAccrual> claimOpen(UUID companyId, UUID afterId, int limit);

    List<UUID> findAccruedTripIds(UUID companyId, Collection<UUID> tripIds);

    List<FreightAccrual> findByCompanyIdAndIdIn(UUID companyId, Collection<UUID> ids);

    Optional<FreightAccrual> findByIdAndCompanyId(UUID id, UUID companyId);

    /** The serialisation point of every movement: approval, sweep and a person's reversal. */
    Optional<FreightAccrual> findByIdAndCompanyIdForUpdate(UUID id, UUID companyId);

    /** Cross-tenant, for the scheduled sweep only: whom to visit for adjustments. */
    List<UUID> findCompaniesWithOpenAccruals();

    Optional<FreightAccrual> findForUpdate(UUID companyId, UUID tripId, String currency);

    FreightAccrual save(FreightAccrual entity);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    FreightAccrual saveAndFlush(FreightAccrual entity);

    /**
     * What a list of the company's accruals is narrowed by; every part is optional. {@code currency} is
     * already an upper-case code.
     */
    record Criteria(LocalDate serviceDateFrom, LocalDate serviceDateTo, UUID carrierId, String currency,
            AccrualStatus status) {
    }

    /** One page of the company's accruals that match, in the order given. */
    PageResponse<FreightAccrual> findPage(UUID companyId, Criteria criteria, List<SortTerm> order, int page,
            int size);

    /**
     * Serialises the birth of a trip's accrual with the approvals that consume it, until the end of the
     * caller's transaction (a transaction-scoped advisory lock keyed on the trip; see the repository).
     */
    void lockTripForAccrual(UUID companyId, UUID tripId);
}
