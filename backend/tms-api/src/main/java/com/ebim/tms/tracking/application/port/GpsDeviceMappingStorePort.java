package com.ebim.tms.tracking.application.port;

import com.ebim.tms.tracking.domain.GpsDeviceMapping;
import java.util.List;
import java.util.UUID;

/**
 * Where a connection's devices and the vehicles they are mapped to are kept
 * ({@code tms.gps_device_mapping}, V85). Implemented in {@code infrastructure} over the JPA
 * repository, with the repository's method names.
 */
public interface GpsDeviceMappingStorePort {

    /** Every device of one connection of the company, by external id. */
    List<GpsDeviceMapping> findByConnectionIdAndCompanyIdOrderByExternalDeviceIdAsc(UUID connectionId, UUID companyId);

    /** How many devices of the connection are mapped to a vehicle. */
    long countByConnectionIdAndCompanyIdAndVehicleIdIsNotNull(UUID connectionId, UUID companyId);

    /**
     * Records a device the provider reported and nobody has mapped yet. Idempotent: a device already
     * known is left untouched. Answers how many rows were inserted (0 or 1).
     */
    int discover(UUID companyId, UUID connectionId, String deviceId);

    List<GpsDeviceMapping> saveAll(List<GpsDeviceMapping> mappings);

    void deleteAll(List<GpsDeviceMapping> mappings);

    /**
     * Sends the pending writes to the database now. The mapping screen clears assignments, flushes,
     * then assigns again, so swapping two trucks between two devices never trips the
     * one-device-per-vehicle index half-way through.
     */
    void flush();
}
