package com.ebim.tms.fleet.infrastructure;

import com.ebim.tms.fleet.application.CarrierFilter;
import com.ebim.tms.fleet.application.port.CarrierStorePort;
import com.ebim.tms.fleet.domain.Carrier;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.persistence.SpringDataPages;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link CarrierStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class CarrierStoreAdapter implements CarrierStorePort {

    private final CarrierRepository carriers;

    public CarrierStoreAdapter(CarrierRepository carriers) {
        this.carriers = carriers;
    }

    @Override
    public boolean existsByCompanyIdAndCode(UUID companyId, String code) {
        return carriers.existsByCompanyIdAndCode(companyId, code);
    }

    @Override
    public boolean existsByCompanyIdAndCodeAndIdNot(UUID companyId, String code, UUID id) {
        return carriers.existsByCompanyIdAndCodeAndIdNot(companyId, code, id);
    }

    @Override
    public boolean existsByCompanyIdAndTaxIdTypeAndTaxIdValue(UUID companyId, String taxIdType, String taxIdValue) {
        return carriers.existsByCompanyIdAndTaxIdTypeAndTaxIdValue(companyId, taxIdType, taxIdValue);
    }

    @Override
    public boolean existsByCompanyIdAndTaxIdTypeAndTaxIdValueAndIdNot(UUID companyId, String taxIdType,
            String taxIdValue, UUID id) {
        return carriers.existsByCompanyIdAndTaxIdTypeAndTaxIdValueAndIdNot(companyId, taxIdType, taxIdValue, id);
    }

    @Override
    public List<Carrier> findByCompanyIdAndCodeIn(UUID companyId, Collection<String> codes) {
        return carriers.findByCompanyIdAndCodeIn(companyId, codes);
    }

    @Override
    public Optional<Carrier> findByIdAndCompanyId(UUID id, UUID companyId) {
        return carriers.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public List<Carrier> findByIdInAndCompanyId(Collection<UUID> ids, UUID companyId) {
        return carriers.findByIdInAndCompanyId(ids, companyId);
    }

    @Override
    public List<Carrier> findAllById(Iterable<UUID> ids) {
        return carriers.findAllById(ids);
    }

    @Override
    public Carrier save(Carrier entity) {
        return carriers.save(entity);
    }

    @Override
    public List<Carrier> saveAll(Iterable<Carrier> entities) {
        return carriers.saveAll(entities);
    }

    @Override
    public Carrier saveAndFlush(Carrier entity) {
        return carriers.saveAndFlush(entity);
    }

    @Override
    public void flush() {
        carriers.flush();
    }

    @Override
    public PageResponse<Carrier> findPage(UUID companyId, CarrierFilter filter, List<SortTerm> order, int page,
            int size) {
        var specification = CarrierSpecifications.matching(companyId, filter.code(), filter.businessName(),
                filter.taxIdValue(), filter.active());
        return SpringDataPages.response(carriers.findAll(specification, SpringDataPages.request(page, size, order)),
                page, size);
    }
}
