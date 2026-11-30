package com.ebim.tms.planning.application;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The live fleet map (ADR-033). Every value has a default, so a deployment that configures
 * nothing gets a working map.
 *
 * @param staleAfter      a position older than this is "sin señal" (default 10 min)
 * @param riskMargin      an ETA this close to the window's end is "en riesgo" (default 15 min)
 * @param refreshInterval how often the screen is told to poll (default 25 s). Polling, not a push
 *                        channel: Supabase Realtime stays deferred (CLAUDE.md)
 * @param maxVehicles     the most trips one poll returns (default 1000, clamped to 2000)
 * @param trackPoints     the most positions the drawer's trail draws (default 120, clamped to 500)
 */
@ConfigurationProperties(prefix = "tms.live-fleet")
public record LiveFleetProperties(Duration staleAfter, Duration riskMargin, Duration refreshInterval,
        Integer maxVehicles, Integer trackPoints) {

    public static final Duration DEFAULT_STALE_AFTER = Duration.ofMinutes(10);
    public static final Duration DEFAULT_RISK_MARGIN = Duration.ofMinutes(15);
    public static final Duration DEFAULT_REFRESH_INTERVAL = Duration.ofSeconds(25);
    public static final int DEFAULT_MAX_VEHICLES = 1000;
    public static final int DEFAULT_TRACK_POINTS = 120;

    public LiveFleetProperties {
        staleAfter = positive(staleAfter, DEFAULT_STALE_AFTER);
        riskMargin = riskMargin == null || riskMargin.isNegative() ? DEFAULT_RISK_MARGIN : riskMargin;
        refreshInterval = positive(refreshInterval, DEFAULT_REFRESH_INTERVAL);
        maxVehicles = clamp(maxVehicles, DEFAULT_MAX_VEHICLES, 2000);
        trackPoints = clamp(trackPoints, DEFAULT_TRACK_POINTS, 500);
    }

    public static LiveFleetProperties defaults() {
        return new LiveFleetProperties(null, null, null, null, null);
    }

    private static Duration positive(Duration configured, Duration fallback) {
        return configured == null || configured.isNegative() || configured.isZero() ? fallback : configured;
    }

    private static int clamp(Integer configured, int fallback, int max) {
        return configured == null || configured <= 0 ? fallback : Math.min(configured, max);
    }
}
