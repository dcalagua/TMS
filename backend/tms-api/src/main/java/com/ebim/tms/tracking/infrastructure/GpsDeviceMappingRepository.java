package com.ebim.tms.tracking.infrastructure;

import com.ebim.tms.tracking.domain.GpsDeviceMapping;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Device -> vehicle mappings of one GPS connection (V85). */
public interface GpsDeviceMappingRepository extends JpaRepository<GpsDeviceMapping, UUID> {

    List<GpsDeviceMapping> findByConnectionIdAndCompanyIdOrderByExternalDeviceIdAsc(UUID connectionId, UUID companyId);

    long countByConnectionIdAndCompanyIdAndVehicleIdIsNotNull(UUID connectionId, UUID companyId);

    long countByConnectionIdAndCompanyId(UUID connectionId, UUID companyId);

    /**
     * Lists a device the generic webhook reported and nobody has mapped, so an administrator can map
     * it. {@code ON CONFLICT DO NOTHING}: two pushes naming the same new device at once must not fail
     * the second push's positions over a list entry.
     */
    @Modifying
    @Query(value = """
            INSERT INTO tms.gps_device_mapping (company_id, connection_id, external_device_id)
            VALUES (:companyId, :connectionId, :deviceId)
            ON CONFLICT (connection_id, external_device_id) DO NOTHING
            """, nativeQuery = true)
    int discover(@Param("companyId") UUID companyId, @Param("connectionId") UUID connectionId,
            @Param("deviceId") String deviceId);
}
