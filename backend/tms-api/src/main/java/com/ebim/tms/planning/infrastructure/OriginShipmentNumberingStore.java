package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.application.port.OriginShipmentNumberingStorePort;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * {@code tms.origin_shipment_numbering} (V94, ADR-042): the prefix an origin numbers its shipments
 * with, and the last value issued. Every statement names the company.
 */
@Repository
public class OriginShipmentNumberingStore implements OriginShipmentNumberingStorePort {

    private final JdbcClient jdbc;

    public OriginShipmentNumberingStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Numbering> all(UUID companyId) {
        return jdbc.sql("""
                SELECT origin_location_id, number_prefix, last_value
                  FROM tms.origin_shipment_numbering
                 WHERE company_id = :companyId
                """)
                .param("companyId", companyId)
                .query((rs, row) -> new Numbering(rs.getObject("origin_location_id", UUID.class),
                        rs.getString("number_prefix"), rs.getLong("last_value")))
                .list();
    }

    @Override
    public Optional<Numbering> find(UUID companyId, UUID originId) {
        return jdbc.sql("""
                SELECT origin_location_id, number_prefix, last_value
                  FROM tms.origin_shipment_numbering
                 WHERE company_id = :companyId AND origin_location_id = :originId
                """)
                .param("companyId", companyId)
                .param("originId", originId)
                .query((rs, row) -> new Numbering(rs.getObject("origin_location_id", UUID.class),
                        rs.getString("number_prefix"), rs.getLong("last_value")))
                .optional();
    }

    /**
     * The next value of the origin's own counter, or empty when the origin has no numbering of its
     * own. {@code UPDATE ... RETURNING} takes the row lock, so two trips created from the same origin
     * at the same moment get consecutive values, never the same one.
     */
    @Override
    public Optional<Numbering> next(UUID companyId, UUID originId) {
        return jdbc.sql("""
                UPDATE tms.origin_shipment_numbering
                   SET last_value = last_value + 1, updated_at = now()
                 WHERE company_id = :companyId AND origin_location_id = :originId
                RETURNING origin_location_id, number_prefix, last_value
                """)
                .param("companyId", companyId)
                .param("originId", originId)
                .query((rs, row) -> new Numbering(rs.getObject("origin_location_id", UUID.class),
                        rs.getString("number_prefix"), rs.getLong("last_value")))
                .optional();
    }

    /** Sets (or changes) the prefix; the counter carries on, so a new prefix never reissues a number. */
    @Override
    public void upsertPrefix(UUID companyId, UUID originId, String prefix, UUID actorId) {
        jdbc.sql("""
                INSERT INTO tms.origin_shipment_numbering (company_id, origin_location_id, number_prefix, updated_by)
                VALUES (:companyId, :originId, :prefix, :actorId)
                ON CONFLICT (company_id, origin_location_id)
                DO UPDATE SET number_prefix = EXCLUDED.number_prefix, updated_by = EXCLUDED.updated_by,
                              updated_at = now()
                """)
                .param("companyId", companyId)
                .param("originId", originId)
                .param("prefix", prefix)
                .param("actorId", actorId)
                .update();
    }
}
