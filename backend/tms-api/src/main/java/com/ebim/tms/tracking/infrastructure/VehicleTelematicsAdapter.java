package com.ebim.tms.tracking.infrastructure;

import com.ebim.tms.shared.reference.VehicleTelematicsPort;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** {@link VehicleTelematicsPort} over {@code tms.gps_device_mapping}, company-scoped in the predicate and by RLS. */
@Component
class VehicleTelematicsAdapter implements VehicleTelematicsPort {

    private final JdbcClient jdbc;

    VehicleTelematicsAdapter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Set<UUID> vehiclesWithGps(UUID companyId, Collection<UUID> vehicleIds) {
        if (companyId == null || vehicleIds == null || vehicleIds.isEmpty()) {
            return Set.of();
        }
        List<UUID> wanted = new ArrayList<>(new LinkedHashSet<>(vehicleIds.stream().filter(Objects::nonNull).toList()));
        if (wanted.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(jdbc.sql("""
                SELECT DISTINCT m.vehicle_id
                FROM tms.gps_device_mapping m
                JOIN tms.gps_provider_connection c ON c.id = m.connection_id AND c.company_id = m.company_id
                WHERE m.company_id = :companyId
                  AND c.enabled
                  AND m.vehicle_id = ANY (ARRAY[:vehicleIds]::uuid[])
                """)
                .param("companyId", companyId)
                .param("vehicleIds", wanted)
                .query(UUID.class)
                .list());
    }
}
