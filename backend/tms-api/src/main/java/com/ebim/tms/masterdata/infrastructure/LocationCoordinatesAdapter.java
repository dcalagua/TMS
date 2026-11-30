package com.ebim.tms.masterdata.infrastructure;

import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditAction;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.audit.AuditAggregateType;
import com.ebim.tms.shared.audit.AuditRecorder;
import com.ebim.tms.shared.reference.LocationCoordinatesPort;
import com.ebim.tms.shared.security.CompanyScope;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * {@code masterdata}'s answer to {@link LocationCoordinatesPort} (V82). A two-column update of
 * {@code tms.location}: the geography column is generated from the pair, and the company predicate is
 * in the statement, as in every finder of this module.
 */
@Component
class LocationCoordinatesAdapter implements LocationCoordinatesPort {

    private final JdbcClient jdbc;
    private final AuditActorProvider actors;
    private final AuditRecorder audit;

    LocationCoordinatesAdapter(JdbcClient jdbc, AuditActorProvider actors, AuditRecorder audit) {
        this.jdbc = jdbc;
        this.actors = actors;
        this.audit = audit;
    }

    @Override
    public Optional<LocationCoordinates> find(UUID companyId, UUID locationId) {
        return jdbc.sql("""
                SELECT id, code, name, address, latitude, longitude
                  FROM tms.location
                 WHERE id = :id AND company_id = :companyId
                """)
                .param("id", locationId).param("companyId", companyId)
                .query((rs, row) -> new LocationCoordinates(rs.getObject("id", UUID.class), rs.getString("code"),
                        rs.getString("name"), rs.getString("address"), rs.getBigDecimal("latitude"),
                        rs.getBigDecimal("longitude")))
                .optional();
    }

    @Override
    public void correct(CompanyScope scope, UUID locationId, BigDecimal latitude, BigDecimal longitude,
            UUID proposalId) {
        UUID actorId = actors.writerAppUserId();
        int updated = jdbc.sql("""
                UPDATE tms.location
                   SET latitude = :latitude, longitude = :longitude, updated_by = :actorId,
                       -- V79 provenance: a fix taken at the customer's door by the driver (V82 proposal).
                       geo_source = 'FIELD_CAPTURED', geo_precision = 'ADDRESS', geocoded_at = NULL
                 WHERE id = :id AND company_id = :companyId
                """)
                .param("latitude", latitude).param("longitude", longitude).param("actorId", actorId)
                .param("id", locationId).param("companyId", scope.companyId())
                .update();
        if (updated == 0) {
            throw new ResourceNotFoundException("Location not found.");
        }
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("latitude", latitude.toPlainString());
        metadata.put("longitude", longitude.toPlainString());
        metadata.put("source", "DRIVER_PROPOSAL");
        metadata.put("proposalId", proposalId.toString());
        audit.record(scope, AuditAggregateType.LOCATION, locationId, AuditAction.UPDATE, metadata);
    }
}
