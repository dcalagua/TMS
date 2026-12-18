package com.ebim.tms.fleet.infrastructure;

import com.ebim.tms.fleet.application.VehicleFilter;
import com.ebim.tms.fleet.application.port.VehicleStorePort;
import com.ebim.tms.fleet.domain.Vehicle;
import com.ebim.tms.fleet.domain.VehicleAvailabilityStatus;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.persistence.SpringDataPages;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link VehicleStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class VehicleStoreAdapter implements VehicleStorePort {

    private final VehicleRepository vehicles;

    public VehicleStoreAdapter(VehicleRepository vehicles) {
        this.vehicles = vehicles;
    }

    @Override
    public boolean existsByCompanyIdAndCode(UUID companyId, String code) {
        return vehicles.existsByCompanyIdAndCode(companyId, code);
    }

    @Override
    public boolean existsByCompanyIdAndCodeAndIdNot(UUID companyId, String code, UUID id) {
        return vehicles.existsByCompanyIdAndCodeAndIdNot(companyId, code, id);
    }

    @Override
    public boolean existsByCompanyIdAndLicensePlate(UUID companyId, String licensePlate) {
        return vehicles.existsByCompanyIdAndLicensePlate(companyId, licensePlate);
    }

    @Override
    public boolean existsByCompanyIdAndLicensePlateAndIdNot(UUID companyId, String licensePlate, UUID id) {
        return vehicles.existsByCompanyIdAndLicensePlateAndIdNot(companyId, licensePlate, id);
    }

    @Override
    public List<Vehicle> findByCompanyIdAndActiveTrue(UUID companyId) {
        return vehicles.findByCompanyIdAndActiveTrue(companyId);
    }

    @Override
    public List<Vehicle> findByCompanyIdAndActiveTrueAndAvailabilityStatus(UUID companyId,
            VehicleAvailabilityStatus availabilityStatus) {
        return vehicles.findByCompanyIdAndActiveTrueAndAvailabilityStatus(companyId, availabilityStatus);
    }

    @Override
    public List<Vehicle> findByCompanyIdAndCodeIn(UUID companyId, Collection<String> codes) {
        return vehicles.findByCompanyIdAndCodeIn(companyId, codes);
    }

    @Override
    public List<Vehicle> findByCompanyIdAndLicensePlateIn(UUID companyId, Collection<String> licensePlates) {
        return vehicles.findByCompanyIdAndLicensePlateIn(companyId, licensePlates);
    }

    @Override
    public Optional<Vehicle> findByIdAndCompanyId(UUID id, UUID companyId) {
        return vehicles.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public List<Vehicle> findByIdInAndCompanyId(Collection<UUID> ids, UUID companyId) {
        return vehicles.findByIdInAndCompanyId(ids, companyId);
    }

    @Override
    public Vehicle save(Vehicle entity) {
        return vehicles.save(entity);
    }

    @Override
    public List<Vehicle> saveAll(Iterable<Vehicle> entities) {
        return vehicles.saveAll(entities);
    }

    @Override
    public Vehicle saveAndFlush(Vehicle entity) {
        return vehicles.saveAndFlush(entity);
    }

    @Override
    public void flush() {
        vehicles.flush();
    }

    @Override
    public PageResponse<Vehicle> findPage(UUID companyId, VehicleFilter filter, List<SortTerm> order, int page,
            int size) {
        var specification = VehicleSpecifications.matching(companyId, filter.code(), filter.licensePlate(),
                filter.carrierId(), filter.vehicleTypeId(), filter.availabilityStatus(), filter.active());
        return SpringDataPages.response(vehicles.findAll(specification, SpringDataPages.request(page, size, order)),
                page, size);
    }
}
