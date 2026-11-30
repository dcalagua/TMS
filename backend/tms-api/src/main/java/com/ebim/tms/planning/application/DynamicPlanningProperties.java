package com.ebim.tms.planning.application;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Same-day replanning (ADR-037), {@code tms.planning.dynamic.*}.
 *
 * @param positionMaxAge    how old a reported position may be and still be where a re-optimisation
 *                          starts from (default 30 min). Older, the vehicle is placed at the last stop
 *                          it resolved: a stale dot is worse than a known stop
 * @param maxCandidateTrips how many of today's trips an urgent order is measured against in detail
 *                          (default 12, at most 50). They are short-listed by straight-line distance to
 *                          the order's destination first, so the routing port is asked about a dozen
 *                          trips, not the whole fleet
 */
@ConfigurationProperties(prefix = "tms.planning.dynamic")
public record DynamicPlanningProperties(Duration positionMaxAge, Integer maxCandidateTrips) {

    public static final Duration DEFAULT_POSITION_MAX_AGE = Duration.ofMinutes(30);
    public static final int DEFAULT_MAX_CANDIDATE_TRIPS = 12;

    public DynamicPlanningProperties {
        positionMaxAge = positionMaxAge == null || positionMaxAge.isNegative() || positionMaxAge.isZero()
                ? DEFAULT_POSITION_MAX_AGE : positionMaxAge;
        maxCandidateTrips = maxCandidateTrips == null || maxCandidateTrips <= 0
                ? DEFAULT_MAX_CANDIDATE_TRIPS : Math.min(maxCandidateTrips, 50);
    }

    public static DynamicPlanningProperties defaults() {
        return new DynamicPlanningProperties(null, null);
    }
}
