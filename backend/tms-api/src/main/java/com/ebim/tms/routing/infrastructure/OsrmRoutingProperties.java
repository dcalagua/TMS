package com.ebim.tms.routing.infrastructure;

import java.time.Duration;
import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code tms.routing.osrm.*} - read only when {@code tms.routing.provider=OSRM} (ADR-010 addendum).
 *
 * @param baseUrl            the OSRM server, e.g. {@code http://osrm:5000}. Required for OSRM: with
 *                           it blank the adapter reports itself unavailable and the local estimate
 *                           answers everything, exactly as with {@code GEODESIC}
 * @param profile            the routing profile the server was built with; {@code driving}
 * @param connectTimeout     to open a connection, default 2 s
 * @param requestTimeout     for one {@code /route} request, default 5 s
 * @param matrixTimeout      for one {@code /table} request, default 20 s - a 50 x 50 table is one
 *                           request and takes longer than one leg
 * @param maxTableLocations  the server's {@code --max-table-size} (OSRM's default is 100); larger
 *                           matrices are split into blocks that fit
 * @param failureThreshold   consecutive failures before the adapter stops being asked, default 3
 * @param cooldown           how long it then stays unasked, default 30 s
 */
@ConfigurationProperties(prefix = "tms.routing.osrm")
public record OsrmRoutingProperties(
        String baseUrl,
        String profile,
        Duration connectTimeout,
        Duration requestTimeout,
        Duration matrixTimeout,
        Integer maxTableLocations,
        Integer failureThreshold,
        Duration cooldown) {

    public static final String DEFAULT_PROFILE = "driving";
    public static final int DEFAULT_MAX_TABLE_LOCATIONS = 100;

    public OsrmRoutingProperties {
        baseUrl = baseUrl == null || baseUrl.isBlank() ? null : baseUrl.trim().replaceAll("/+$", "");
        profile = profile == null || profile.isBlank() ? DEFAULT_PROFILE
                : profile.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
        if (profile.isEmpty()) {
            profile = DEFAULT_PROFILE;
        }
        connectTimeout = positive(connectTimeout, Duration.ofSeconds(2));
        requestTimeout = positive(requestTimeout, Duration.ofSeconds(5));
        matrixTimeout = positive(matrixTimeout, Duration.ofSeconds(20));
        maxTableLocations = maxTableLocations == null || maxTableLocations < 2 ? DEFAULT_MAX_TABLE_LOCATIONS
                : maxTableLocations;
        failureThreshold = failureThreshold == null || failureThreshold < 1 ? 3 : failureThreshold;
        cooldown = cooldown == null || cooldown.isNegative() ? Duration.ofSeconds(30) : cooldown;
    }

    private static Duration positive(Duration configured, Duration fallback) {
        return configured == null || configured.isZero() || configured.isNegative() ? fallback : configured;
    }
}
