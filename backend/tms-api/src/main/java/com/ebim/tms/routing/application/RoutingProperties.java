package com.ebim.tms.routing.application;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * How routing behaves, tunable per deployment (migration V38). Mirrors {@code TrackingProperties}'
 * shape: a record whose compact constructor normalises anything absent or nonsensical to a working
 * default, so a half-written {@code application.yml} degrades to sane behaviour instead of failing
 * to start.
 *
 * @param cacheTtl        how long a computed estimate stays usable. A road does not move; what
 *                        changes is traffic and roadworks, so this is a freshness policy rather
 *                        than a correctness one. Thirty days by default - long enough that a
 *                        night's planning costs almost no provider calls, short enough that a
 *                        rebuilt road is picked up within a billing cycle
 * @param averageSpeedKph the speed the local estimate assumes when nothing better is known. One
 *                        figure and not a curve: a curve would imply knowledge of road classes
 *                        this estimate does not have
 * @param urbanSpeedKph   the speed assumed for short hops, where stop-start driving dominates.
 *                        Two bands rather than one because the difference between a 3 km city
 *                        delivery and a 300 km line-haul is not a rounding error - assuming one
 *                        speed for both makes every urban round trip look an hour shorter than it is
 * @param urbanThresholdKm below this distance the urban speed applies
 * @param providerTimeout  how long a routing provider gets before the local estimate is used
 *                         instead. Applied by {@code RoutingService}, not left to each adapter
 * @param matrixLimit      how many legs of one matrix go through the cache and the provider. The
 *                         rest are answered with the local estimate, uncached and marked FALLBACK
 *                         (ADR-034 scale addendum) - a budget on cost, never on whether a leg gets
 *                         a distance. Default 250 000 (a 500-place day), ceiling 1 000 000 (a
 *                         1000-place day, {@code AutoPlanningService}'s own order ceiling)
 * @param matrixBulkThreshold above this many legs a matrix takes the bulk path: the cache read and
 *                         written in blocks, the provider asked in blocks of origins and, with no
 *                         road provider, no database at all. Default 2500 - every matrix the
 *                         product asked before the scale work keeps its leg-by-leg path
 * @param matrixChunkOrigins how many origins (whole rows) one provider request of the bulk path
 *                         carries, so one failing request degrades only its own rows. Default 100
 */
@ConfigurationProperties(prefix = "tms.routing")
public record RoutingProperties(
        Duration cacheTtl,
        Integer averageSpeedKph,
        Integer urbanSpeedKph,
        Integer urbanThresholdKm,
        Duration providerTimeout,
        Integer matrixLimit,
        Integer matrixBulkThreshold,
        Integer matrixChunkOrigins) {

    public static final Duration DEFAULT_CACHE_TTL = Duration.ofDays(30);
    public static final int DEFAULT_AVERAGE_SPEED_KPH = 60;
    public static final int DEFAULT_URBAN_SPEED_KPH = 25;
    public static final int DEFAULT_URBAN_THRESHOLD_KM = 15;
    public static final Duration DEFAULT_PROVIDER_TIMEOUT = Duration.ofSeconds(5);
    /** 500 x 500: a large distribution day measured in full (ADR-034 scale addendum). */
    public static final int DEFAULT_MATRIX_LIMIT = 250_000;

    /** 1000 x 1000, the most orders one automatic plan considers. */
    public static final int MAX_MATRIX_LIMIT = 1_000_000;

    /** The pre-scale budget: matrices up to this size keep the leg-by-leg cache path. */
    public static final int DEFAULT_MATRIX_BULK_THRESHOLD = 2500;

    public static final int DEFAULT_MATRIX_CHUNK_ORIGINS = 100;

    public RoutingProperties {
        cacheTtl = positive(cacheTtl, DEFAULT_CACHE_TTL);
        averageSpeedKph = positive(averageSpeedKph, DEFAULT_AVERAGE_SPEED_KPH);
        urbanSpeedKph = positive(urbanSpeedKph, DEFAULT_URBAN_SPEED_KPH);
        urbanThresholdKm = atLeastZero(urbanThresholdKm, DEFAULT_URBAN_THRESHOLD_KM);
        providerTimeout = positive(providerTimeout, DEFAULT_PROVIDER_TIMEOUT);
        matrixLimit = clampMatrixLimit(matrixLimit);
        matrixBulkThreshold = atLeastZero(matrixBulkThreshold, DEFAULT_MATRIX_BULK_THRESHOLD);
        matrixChunkOrigins = positive(matrixChunkOrigins, DEFAULT_MATRIX_CHUNK_ORIGINS);
    }

    private static Duration positive(Duration configured, Duration fallback) {
        return configured == null || configured.isNegative() || configured.isZero() ? fallback : configured;
    }

    private static int positive(Integer configured, int fallback) {
        return configured == null || configured <= 0 ? fallback : configured;
    }

    private static int atLeastZero(Integer configured, int fallback) {
        return configured == null || configured < 0 ? fallback : configured;
    }

    private static int clampMatrixLimit(Integer configured) {
        if (configured == null || configured <= 0) {
            return DEFAULT_MATRIX_LIMIT;
        }
        return Math.min(configured, MAX_MATRIX_LIMIT);
    }
}
