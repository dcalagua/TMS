package com.ebim.tms.masterdata.infrastructure;

import com.ebim.tms.masterdata.application.ZoneFilter;
import com.ebim.tms.masterdata.application.port.ZoneStorePort;
import com.ebim.tms.masterdata.domain.Zone;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.persistence.SpringDataPages;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link ZoneStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class ZoneStoreAdapter implements ZoneStorePort {

    private final ZoneRepository zones;

    public ZoneStoreAdapter(ZoneRepository zones) {
        this.zones = zones;
    }

    @Override
    public boolean existsByCompanyIdAndCode(UUID companyId, String code) {
        return zones.existsByCompanyIdAndCode(companyId, code);
    }

    @Override
    public boolean existsByCompanyIdAndCodeAndIdNot(UUID companyId, String code, UUID id) {
        return zones.existsByCompanyIdAndCodeAndIdNot(companyId, code, id);
    }

    @Override
    public Optional<Zone> findByCompanyIdAndCode(UUID companyId, String code) {
        return zones.findByCompanyIdAndCode(companyId, code);
    }

    @Override
    public List<Zone> findByCompanyIdAndCodeIn(UUID companyId, Collection<String> codes) {
        return zones.findByCompanyIdAndCodeIn(companyId, codes);
    }

    @Override
    public Optional<Zone> findByIdAndCompanyId(UUID id, UUID companyId) {
        return zones.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public List<Zone> findAllById(Iterable<UUID> ids) {
        return zones.findAllById(ids);
    }

    @Override
    public Zone save(Zone entity) {
        return zones.save(entity);
    }

    @Override
    public Zone saveAndFlush(Zone entity) {
        return zones.saveAndFlush(entity);
    }

    @Override
    public PageResponse<Zone> findPage(UUID companyId, ZoneFilter filter, List<SortTerm> order, int page, int size) {
        var specification = ZoneSpecifications.matching(companyId, filter.code(), filter.name(), filter.active());
        return SpringDataPages.response(zones.findAll(specification, SpringDataPages.request(page, size, order)),
                page, size);
    }
}
