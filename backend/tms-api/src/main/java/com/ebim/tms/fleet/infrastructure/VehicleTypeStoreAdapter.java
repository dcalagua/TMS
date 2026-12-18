package com.ebim.tms.fleet.infrastructure;

import com.ebim.tms.fleet.application.VehicleTypeFilter;
import com.ebim.tms.fleet.application.port.VehicleTypeStorePort;
import com.ebim.tms.fleet.domain.VehicleType;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.persistence.SpringDataPages;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link VehicleTypeStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class VehicleTypeStoreAdapter implements VehicleTypeStorePort {

    private final VehicleTypeRepository vehicleTypes;

    public VehicleTypeStoreAdapter(VehicleTypeRepository vehicleTypes) {
        this.vehicleTypes = vehicleTypes;
    }

    @Override
    public boolean existsByCompanyIdAndCode(UUID companyId, String code) {
        return vehicleTypes.existsByCompanyIdAndCode(companyId, code);
    }

    @Override
    public boolean existsByCompanyIdAndCodeAndIdNot(UUID companyId, String code, UUID id) {
        return vehicleTypes.existsByCompanyIdAndCodeAndIdNot(companyId, code, id);
    }

    @Override
    public List<VehicleType> findByCompanyIdAndCodeIn(UUID companyId, Collection<String> codes) {
        return vehicleTypes.findByCompanyIdAndCodeIn(companyId, codes);
    }

    @Override
    public Optional<VehicleType> findByIdAndCompanyId(UUID id, UUID companyId) {
        return vehicleTypes.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public List<VehicleType> findByIdInAndCompanyId(Collection<UUID> ids, UUID companyId) {
        return vehicleTypes.findByIdInAndCompanyId(ids, companyId);
    }

    @Override
    public List<VehicleType> findAllById(Iterable<UUID> ids) {
        return vehicleTypes.findAllById(ids);
    }

    @Override
    public VehicleType save(VehicleType entity) {
        return vehicleTypes.save(entity);
    }

    @Override
    public List<VehicleType> saveAll(Iterable<VehicleType> entities) {
        return vehicleTypes.saveAll(entities);
    }

    @Override
    public VehicleType saveAndFlush(VehicleType entity) {
        return vehicleTypes.saveAndFlush(entity);
    }

    @Override
    public void flush() {
        vehicleTypes.flush();
    }

    @Override
    public PageResponse<VehicleType> findPage(UUID companyId, VehicleTypeFilter filter, List<SortTerm> order,
            int page, int size) {
        var specification = VehicleTypeSpecifications.matching(companyId, filter.code(), filter.name(),
                filter.bodyType(), filter.active());
        return SpringDataPages.response(vehicleTypes.findAll(specification, SpringDataPages.request(page, size,
                order)), page, size);
    }
}
