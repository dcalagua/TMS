package com.ebim.tms.rates.infrastructure;

import com.ebim.tms.rates.application.RateCardFilter;
import com.ebim.tms.rates.application.port.RateCardStorePort;
import com.ebim.tms.rates.domain.RateCard;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.persistence.SpringDataPages;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;

/**
 * {@link RateCardStorePort} over Spring Data. A pass-through, except {@link #findPage}, which turns the
 * filter into a specification and the order into a {@code Sort} - Spring Data's vocabulary stays here (J-02).
 */
@Component
public class RateCardStoreAdapter implements RateCardStorePort {

    private final RateCardRepository rateCards;

    public RateCardStoreAdapter(RateCardRepository rateCards) {
        this.rateCards = rateCards;
    }

    @Override
    public Optional<RateCard> findByIdAndCompanyId(UUID id, UUID companyId) {
        return rateCards.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public boolean existsByCompanyIdAndCode(UUID companyId, String code) {
        return rateCards.existsByCompanyIdAndCode(companyId, code);
    }

    @Override
    public boolean existsByCompanyIdAndCodeAndIdNot(UUID companyId, String code, UUID id) {
        return rateCards.existsByCompanyIdAndCodeAndIdNot(companyId, code, id);
    }

    @Override
    public List<RateCard> findByCompanyIdAndCarrierIdAndActiveTrue(UUID companyId, UUID carrierId) {
        return rateCards.findByCompanyIdAndCarrierIdAndActiveTrue(companyId, carrierId);
    }

    @Override
    public RateCard saveAndFlush(RateCard card) {
        return rateCards.saveAndFlush(card);
    }

    @Override
    public PageResponse<RateCard> findPage(UUID companyId, RateCardFilter filter, List<SortTerm> order, int page,
            int size) {
        var specification = RateCardSpecifications.matching(companyId, filter.code(), filter.name(),
                filter.carrierId(), filter.scope(), filter.vehicleTypeId(), filter.currency(), filter.onDate(),
                filter.active());
        Page<RateCard> found = rateCards.findAll(specification, SpringDataPages.request(page, size, order));
        return SpringDataPages.response(found, page, size);
    }
}
