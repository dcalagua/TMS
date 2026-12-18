package com.ebim.tms.appointments.infrastructure;

import com.ebim.tms.appointments.application.port.LocationResourceStorePort;
import com.ebim.tms.appointments.domain.LocationResource;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link LocationResourceStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class LocationResourceStoreAdapter implements LocationResourceStorePort {

    private final LocationResourceRepository resources;

    public LocationResourceStoreAdapter(LocationResourceRepository resources) {
        this.resources = resources;
    }

    @Override
    public Optional<LocationResource> findByIdAndCompanyId(UUID id, UUID companyId) {
        return resources.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public List<LocationResource> findByCompanyIdAndLocationIdOrderByCodeAsc(UUID companyId, UUID locationId) {
        return resources.findByCompanyIdAndLocationIdOrderByCodeAsc(companyId, locationId);
    }

    @Override
    public List<LocationResource> findByCompanyIdAndIdIn(UUID companyId, Collection<UUID> ids) {
        return resources.findByCompanyIdAndIdIn(companyId, ids);
    }

    @Override
    public boolean existsByLocationIdAndCode(UUID locationId, String code) {
        return resources.existsByLocationIdAndCode(locationId, code);
    }

    @Override
    public boolean existsByLocationIdAndCodeAndIdNot(UUID locationId, String code, UUID id) {
        return resources.existsByLocationIdAndCodeAndIdNot(locationId, code, id);
    }

    @Override
    public LocationResource saveAndFlush(LocationResource resource) {
        return resources.saveAndFlush(resource);
    }
}
