package com.ebim.tms.tracking.application;

import com.ebim.tms.tracking.domain.GpsProviderConnection;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * A GPS connection as the screen sees it (V85). Carries whether a credential is stored and its hint -
 * never the credential: there is no field here that could hold one.
 *
 * @param webhookPath the path a generic-webhook vendor posts to, relative to the API host
 * @param pollingEnabled whether this deployment polls at all ({@code tms.gps.polling.enabled}); a
 *     polled connection on a deployment with polling off says so instead of looking broken
 */
public record GpsConnectionView(
        UUID id,
        String provider,
        String displayName,
        boolean enabled,
        String sourceSlug,
        String endpointUrl,
        String accountLabel,
        boolean credentialConfigured,
        String credentialHint,
        OffsetDateTime credentialUpdatedAt,
        Map<String, String> fieldMapping,
        int pollIntervalSeconds,
        boolean polled,
        boolean pollingEnabled,
        String webhookPath,
        OffsetDateTime lastPollAt,
        String lastPollStatus,
        String lastPollError,
        Integer lastPollPositions,
        int consecutiveFailures,
        OffsetDateTime circuitOpenUntil,
        OffsetDateTime nextPollAt,
        OffsetDateTime lastReceivedAt,
        long mappedDevices,
        long version,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {

    public static final String WEBHOOK_PATH = "/integration/v1/gps/%s/positions";

    static GpsConnectionView of(GpsProviderConnection connection, Map<String, String> fieldMapping,
            long mappedDevices, boolean pollingEnabled) {
        boolean polled = connection.provider().polled();
        return new GpsConnectionView(connection.id(), connection.provider().name(), connection.displayName(),
                connection.enabled(), connection.sourceSlug(), connection.endpointUrl(), connection.accountLabel(),
                connection.hasCredential(), connection.credentialHint(), connection.credentialUpdatedAt(),
                polled ? null : fieldMapping, connection.pollIntervalSeconds(), polled, pollingEnabled,
                polled ? null : WEBHOOK_PATH.formatted(connection.id()), connection.lastPollAt(),
                connection.lastPollStatus(), connection.lastPollError(), connection.lastPollPositions(),
                connection.consecutiveFailures(), connection.circuitOpenUntil(), connection.nextPollAt(),
                connection.lastReceivedAt(), mappedDevices, connection.version(), connection.createdAt(),
                connection.updatedAt());
    }
}
