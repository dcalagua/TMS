package com.ebim.tms.fleet.infrastructure;

import com.ebim.tms.fleet.application.port.ResourceUnavailabilityStorePort;
import com.ebim.tms.fleet.domain.ResourceUnavailability;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link ResourceUnavailabilityStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class ResourceUnavailabilityStoreAdapter implements ResourceUnavailabilityStorePort {

    private final ResourceUnavailabilityRepository unavailabilities;

    public ResourceUnavailabilityStoreAdapter(ResourceUnavailabilityRepository unavailabilities) {
        this.unavailabilities = unavailabilities;
    }

    @Override
    public List<ResourceUnavailability> findByCompanyIdAndDriverIdOrderByStartsAtDesc(UUID companyId, UUID driverId) {
        return unavailabilities.findByCompanyIdAndDriverIdOrderByStartsAtDesc(companyId, driverId);
    }

    @Override
    public List<ResourceUnavailability> findByCompanyIdAndVehicleIdOrderByStartsAtDesc(UUID companyId,
            UUID vehicleId) {
        return unavailabilities.findByCompanyIdAndVehicleIdOrderByStartsAtDesc(companyId, vehicleId);
    }

    @Override
    public Optional<ResourceUnavailability> findByIdAndCompanyId(UUID id, UUID companyId) {
        return unavailabilities.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public List<ResourceUnavailability> findCovering(UUID companyId, UUID vehicleId, UUID driverId,
            OffsetDateTime at) {
        return unavailabilities.findCovering(companyId, vehicleId, driverId, at);
    }

    @Override
    public List<ResourceUnavailability> findOverlapping(UUID companyId, UUID vehicleId, UUID driverId,
            OffsetDateTime from, OffsetDateTime until) {
        return unavailabilities.findOverlapping(companyId, vehicleId, driverId, from, until);
    }

    @Override
    public List<ResourceUnavailability> findOverlappingAny(UUID companyId, Collection<UUID> vehicleIds,
            Collection<UUID> driverIds, OffsetDateTime from, OffsetDateTime until) {
        return unavailabilities.findOverlappingAny(companyId, vehicleIds, driverIds, from, until);
    }

    @Override
    public ResourceUnavailability saveAndFlush(ResourceUnavailability entity) {
        return unavailabilities.saveAndFlush(entity);
    }

    @Override
    public void delete(ResourceUnavailability entity) {
        unavailabilities.delete(entity);
    }
}
