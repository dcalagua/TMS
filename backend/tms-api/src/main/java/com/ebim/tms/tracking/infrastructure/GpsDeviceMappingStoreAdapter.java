package com.ebim.tms.tracking.infrastructure;

import com.ebim.tms.tracking.application.port.GpsDeviceMappingStorePort;
import com.ebim.tms.tracking.domain.GpsDeviceMapping;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * {@link GpsDeviceMappingStorePort} over Spring Data, as a pass-through (see
 * {@link GpsConnectionStoreAdapter} for why).
 */
@Component
public class GpsDeviceMappingStoreAdapter implements GpsDeviceMappingStorePort {

    private final GpsDeviceMappingRepository mappings;

    public GpsDeviceMappingStoreAdapter(GpsDeviceMappingRepository mappings) {
        this.mappings = mappings;
    }

    @Override
    public List<GpsDeviceMapping> findByConnectionIdAndCompanyIdOrderByExternalDeviceIdAsc(UUID connectionId,
            UUID companyId) {
        return mappings.findByConnectionIdAndCompanyIdOrderByExternalDeviceIdAsc(connectionId, companyId);
    }

    @Override
    public long countByConnectionIdAndCompanyIdAndVehicleIdIsNotNull(UUID connectionId, UUID companyId) {
        return mappings.countByConnectionIdAndCompanyIdAndVehicleIdIsNotNull(connectionId, companyId);
    }

    @Override
    public int discover(UUID companyId, UUID connectionId, String deviceId) {
        return mappings.discover(companyId, connectionId, deviceId);
    }

    @Override
    public List<GpsDeviceMapping> saveAll(List<GpsDeviceMapping> toSave) {
        return mappings.saveAll(toSave);
    }

    @Override
    public void deleteAll(List<GpsDeviceMapping> toDelete) {
        mappings.deleteAll(toDelete);
    }

    @Override
    public void flush() {
        mappings.flush();
    }
}
