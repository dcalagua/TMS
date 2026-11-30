package com.ebim.tms.tracking.application;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings for GPS vendor connections, under {@code tms.gps} (V85, ADR-007 addendum). Every value has
 * a safe default, so a deployment that sets nothing has polling off and endpoints held to https on
 * the public internet.
 */
@ConfigurationProperties(prefix = "tms.gps")
public record GpsProperties(Polling polling, Webhook webhook, Duration requestTimeout, Geotab geotab, Wialon wialon,
        Boolean allowInsecureEndpoints, Boolean allowPrivateNetworkEndpoints) {

    /** The floor on any connection's poll interval: a vendor quota is somebody's money. */
    public static final int MIN_POLL_INTERVAL_SECONDS = 30;
    public static final int MAX_POLL_INTERVAL_SECONDS = 3600;

    public GpsProperties {
        polling = polling == null ? new Polling(null, null, null, null, null, null, null, null) : polling;
        webhook = webhook == null ? new Webhook(null, null, null) : webhook;
        requestTimeout = positive(requestTimeout, Duration.ofSeconds(15));
        geotab = geotab == null ? new Geotab(null, null) : geotab;
        wialon = wialon == null ? new Wialon(null, null) : wialon;
        allowInsecureEndpoints = Boolean.TRUE.equals(allowInsecureEndpoints);
        allowPrivateNetworkEndpoints = Boolean.TRUE.equals(allowPrivateNetworkEndpoints);
    }

    public record Polling(Boolean enabled, Duration tick, Integer batchSize, Duration lease, Duration maxBackfill,
            Integer failuresToOpen, Duration openFor, Duration rateLimitBackoff) {

        public Polling {
            enabled = Boolean.TRUE.equals(enabled);
            tick = positive(tick, Duration.ofSeconds(15));
            batchSize = batchSize == null || batchSize <= 0 ? 20 : Math.min(batchSize, 200);
            lease = positive(lease, Duration.ofMinutes(2));
            maxBackfill = positive(maxBackfill, Duration.ofMinutes(10));
            failuresToOpen = failuresToOpen == null || failuresToOpen <= 0 ? 5 : failuresToOpen;
            openFor = positive(openFor, Duration.ofMinutes(15));
            rateLimitBackoff = positive(rateLimitBackoff, Duration.ofMinutes(5));
        }
    }

    public record Webhook(Duration tolerance, Integer maxBodyBytes, Integer maxPositions) {

        public Webhook {
            tolerance = positive(tolerance, Duration.ofMinutes(5));
            maxBodyBytes = maxBodyBytes == null || maxBodyBytes <= 0 ? 1_048_576 : Math.min(maxBodyBytes, 8_388_608);
            maxPositions = maxPositions == null || maxPositions <= 0 ? 500 : Math.min(maxPositions, 5000);
        }
    }

    public record Geotab(String defaultServer, List<String> allowedHosts) {

        public Geotab {
            defaultServer = defaultServer == null || defaultServer.isBlank() ? "https://my.geotab.com"
                    : defaultServer.trim();
            allowedHosts = allowedHosts == null || allowedHosts.isEmpty() ? List.of("geotab.com")
                    : allowedHosts.stream().map(host -> host.trim().toLowerCase(Locale.ROOT))
                            .filter(host -> !host.isEmpty()).toList();
        }
    }

    public record Wialon(String defaultUrl, Duration sessionIdle) {

        public Wialon {
            defaultUrl = defaultUrl == null || defaultUrl.isBlank() ? "https://hst-api.wialon.com" : defaultUrl.trim();
            sessionIdle = positive(sessionIdle, Duration.ofMinutes(4));
        }
    }

    private static Duration positive(Duration configured, Duration fallback) {
        return configured == null || configured.isNegative() || configured.isZero() ? fallback : configured;
    }
}
