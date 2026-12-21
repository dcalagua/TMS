package com.ebim.tms.masterdata.infrastructure;

import com.ebim.tms.masterdata.application.port.LocationFrequencyStorePort;
import com.ebim.tms.masterdata.domain.LocationFrequency;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link LocationFrequencyStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class LocationFrequencyStoreAdapter implements LocationFrequencyStorePort {

    private final LocationFrequencyRepository assignments;

    public LocationFrequencyStoreAdapter(LocationFrequencyRepository assignments) {
        this.assignments = assignments;
    }

    @Override
    public boolean existsByLocationIdAndFrequencyIdAndActiveTrue(UUID locationId, UUID frequencyId) {
        return assignments.existsByLocationIdAndFrequencyIdAndActiveTrue(locationId, frequencyId);
    }

    @Override
    public boolean existsByLocationIdAndFrequencyIdAndActiveTrueAndIdNot(UUID locationId, UUID frequencyId, UUID id) {
        return assignments.existsByLocationIdAndFrequencyIdAndActiveTrueAndIdNot(locationId, frequencyId, id);
    }

    @Override
    public Optional<LocationFrequency> findByIdAndLocationIdAndCompanyId(UUID id, UUID locationId, UUID companyId) {
        return assignments.findByIdAndLocationIdAndCompanyId(id, locationId, companyId);
    }

    @Override
    public List<LocationFrequency> findByLocationIdAndCompanyIdOrderByEffectiveFromAsc(UUID locationId,
            UUID companyId) {
        return assignments.findByLocationIdAndCompanyIdOrderByEffectiveFromAsc(locationId, companyId);
    }

    @Override
    public List<LocationFrequency> findByLocationIdInAndCompanyIdOrderByEffectiveFromAsc(
            Collection<UUID> locationIds, UUID companyId) {
        return assignments.findByLocationIdInAndCompanyIdOrderByEffectiveFromAsc(locationIds, companyId);
    }

    @Override
    public LocationFrequency save(LocationFrequency entity) {
        return assignments.save(entity);
    }

    @Override
    public LocationFrequency saveAndFlush(LocationFrequency entity) {
        return assignments.saveAndFlush(entity);
    }

    @Override
    public void delete(LocationFrequency entity) {
        assignments.delete(entity);
    }
}
