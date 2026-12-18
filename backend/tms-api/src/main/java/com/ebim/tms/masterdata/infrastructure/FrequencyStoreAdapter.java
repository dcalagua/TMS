package com.ebim.tms.masterdata.infrastructure;

import com.ebim.tms.masterdata.application.FrequencyFilter;
import com.ebim.tms.masterdata.application.port.FrequencyStorePort;
import com.ebim.tms.masterdata.domain.Frequency;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.persistence.SpringDataPages;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link FrequencyStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class FrequencyStoreAdapter implements FrequencyStorePort {

    private final FrequencyRepository frequencies;

    public FrequencyStoreAdapter(FrequencyRepository frequencies) {
        this.frequencies = frequencies;
    }

    @Override
    public boolean existsByCompanyIdAndCode(UUID companyId, String code) {
        return frequencies.existsByCompanyIdAndCode(companyId, code);
    }

    @Override
    public boolean existsByCompanyIdAndCodeAndIdNot(UUID companyId, String code, UUID id) {
        return frequencies.existsByCompanyIdAndCodeAndIdNot(companyId, code, id);
    }

    @Override
    public Optional<Frequency> findByIdAndCompanyId(UUID id, UUID companyId) {
        return frequencies.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public List<Frequency> findByIdInAndCompanyId(Collection<UUID> ids, UUID companyId) {
        return frequencies.findByIdInAndCompanyId(ids, companyId);
    }

    @Override
    public List<Frequency> findAllById(Iterable<UUID> ids) {
        return frequencies.findAllById(ids);
    }

    @Override
    public Frequency save(Frequency entity) {
        return frequencies.save(entity);
    }

    @Override
    public Frequency saveAndFlush(Frequency entity) {
        return frequencies.saveAndFlush(entity);
    }

    @Override
    public PageResponse<Frequency> findPage(UUID companyId, FrequencyFilter filter, List<SortTerm> order, int page,
            int size) {
        var specification = FrequencySpecifications.matching(companyId, filter.code(), filter.name(),
                filter.active());
        return SpringDataPages.response(frequencies.findAll(specification, SpringDataPages.request(page, size,
                order)), page, size);
    }
}
