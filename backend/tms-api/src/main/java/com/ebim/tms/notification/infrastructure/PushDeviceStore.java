package com.ebim.tms.notification.infrastructure;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * {@code tms.push_device} (V88, ADR-039). Every statement names the company; a carrier session sees only
 * its own carrier's rows (V88 RESTRICTIVE policy). The registration token is written here and read only
 * by {@link DriverPushOutbox#liveDevices}; no row this class returns carries it.
 */
@Repository
public class PushDeviceStore {

    /** A device as the API and the service see it: no token. */
    public record DeviceRow(UUID id, UUID appUserId, UUID carrierId, String platform, String appVersion,
            OffsetDateTime lastSeenAt, OffsetDateTime createdAt, OffsetDateTime revokedAt) {
    }

    private static final String COLUMNS = """
            SELECT id, app_user_id, carrier_id, platform, app_version, last_seen_at, created_at, revoked_at
              FROM tms.push_device
            """;

    private final JdbcClient jdbc;

    public PushDeviceStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<DeviceRow> findLiveByTokenHash(UUID companyId, String tokenHash) {
        return jdbc.sql(COLUMNS + " WHERE company_id = ? AND token_hash = ? AND revoked_at IS NULL")
                .params(companyId, tokenHash)
                .query(PushDeviceStore::row)
                .optional();
    }

    public Optional<DeviceRow> find(UUID companyId, UUID id) {
        return jdbc.sql(COLUMNS + " WHERE company_id = ? AND id = ?")
                .params(companyId, id)
                .query(PushDeviceStore::row)
                .optional();
    }

    public UUID insert(UUID companyId, UUID appUserId, UUID carrierId, String platform, String registrationToken,
            String tokenHash, String appVersion, OffsetDateTime now) {
        return jdbc.sql("""
                        INSERT INTO tms.push_device (company_id, app_user_id, carrier_id, platform, registration_token,
                            token_hash, app_version, last_seen_at, created_at, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        RETURNING id
                        """)
                .params(companyId, appUserId, carrierId, platform, registrationToken, tokenHash, appVersion, now, now,
                        now)
                .query(UUID.class)
                .single();
    }

    /** The app opened again: same phone, same user - its version and when it was last seen. */
    public void refresh(UUID companyId, UUID id, String platform, String appVersion, OffsetDateTime now) {
        jdbc.sql("UPDATE tms.push_device SET platform = ?, app_version = ?, last_seen_at = ?, updated_at = ? "
                        + "WHERE company_id = ? AND id = ? AND revoked_at IS NULL")
                .params(platform, appVersion, now, now, companyId, id)
                .update();
    }

    public void revoke(UUID companyId, UUID id, String reason, OffsetDateTime now) {
        jdbc.sql("UPDATE tms.push_device SET revoked_at = ?, revoke_reason = ?, updated_at = ? "
                        + "WHERE company_id = ? AND id = ? AND revoked_at IS NULL")
                .params(now, reason, now, companyId, id)
                .update();
    }

    private static DeviceRow row(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        return new DeviceRow(rs.getObject("id", UUID.class), rs.getObject("app_user_id", UUID.class),
                rs.getObject("carrier_id", UUID.class), rs.getString("platform"), rs.getString("app_version"),
                rs.getObject("last_seen_at", OffsetDateTime.class), rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("revoked_at", OffsetDateTime.class));
    }
}
