package com.ebim.tms.notification.application.port;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Where drivers' push devices are kept ({@code tms.push_device}, ADR-039). The registration token is
 * sensitive: it is stored, never returned. Implemented in {@code infrastructure} over JDBC.
 */
public interface PushDeviceStorePort {

    /** A device as the API and the service see it: no token. */
    record DeviceRow(UUID id, UUID appUserId, UUID carrierId, String platform, String appVersion,
            OffsetDateTime lastSeenAt, OffsetDateTime createdAt, OffsetDateTime revokedAt) {
    }

    Optional<DeviceRow> findLiveByTokenHash(UUID companyId, String tokenHash);

    Optional<DeviceRow> find(UUID companyId, UUID id);

    UUID insert(UUID companyId, UUID appUserId, UUID carrierId, String platform, String registrationToken,
            String tokenHash, String appVersion, OffsetDateTime now);

    /** The app opened again: same phone, same user - its version and when it was last seen. */
    void refresh(UUID companyId, UUID id, String platform, String appVersion, OffsetDateTime now);

    void revoke(UUID companyId, UUID id, String reason, OffsetDateTime now);
}
