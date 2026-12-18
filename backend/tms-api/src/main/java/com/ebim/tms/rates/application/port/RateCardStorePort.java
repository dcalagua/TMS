package com.ebim.tms.rates.application.port;

import com.ebim.tms.rates.application.RateCardFilter;
import com.ebim.tms.rates.domain.RateCard;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where rate cards are kept. Implemented in {@code infrastructure} over the JPA repository, with its
 * method names; every finder is company-scoped.
 */
public interface RateCardStorePort {

    Optional<RateCard> findByIdAndCompanyId(UUID id, UUID companyId);

    boolean existsByCompanyIdAndCode(UUID companyId, String code);

    boolean existsByCompanyIdAndCodeAndIdNot(UUID companyId, String code, UUID id);

    /**
     * One carrier's live agreements; which one applies is {@code RateCardSelector}'s rule, not a
     * {@code WHERE} clause.
     */
    List<RateCard> findByCompanyIdAndCarrierIdAndActiveTrue(UUID companyId, UUID carrierId);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    RateCard saveAndFlush(RateCard card);

    /**
     * One page of the company's rate cards that match the filter, in the order given. The order is
     * the service's decision (the sortable properties and the default are its rules); the store only
     * runs it.
     */
    PageResponse<RateCard> findPage(UUID companyId, RateCardFilter filter, List<SortTerm> order, int page, int size);
}
