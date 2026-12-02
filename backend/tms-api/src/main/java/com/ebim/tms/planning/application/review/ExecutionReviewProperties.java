package com.ebim.tms.planning.application.review;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The execution review (ADR-047), {@code tms.execution-review.*}. Every value has a default, so a
 * deployment that configures nothing gets the review with the thresholds of
 * {@link ExecutionReviewAnalyzer.Thresholds#defaults()}.
 *
 * @param longStopMinutes      an unplanned stop at least this long is a finding (15)
 * @param stationaryRadiusM    positions within this many metres of each other are "not moving" (100)
 * @param slowSpeedKph         moving slower than this is "slow" (10 km/h)
 * @param slowMinutes          slow for at least this long is a finding (15)
 * @param waitToleranceMinutes minutes over the planned service time before a wait is a finding (10)
 * @param depotToleranceMinutes minutes after the planned departure before it is late (15)
 * @param locationMismatchM    «Llegué» further than this from the stored location is a finding (200)
 * @param defaultGeofenceM     the "at the place" radius of a location without its own geofence (150)
 * @param gpsGapMinutes        a gap between positions longer than this is uncovered GPS (10)
 * @param jobEnabled           the background review of completed trips (default true)
 * @param jobInterval          how often the background review runs (default 5 min)
 * @param jobBatchSize         trips reviewed per company per run (default 50)
 * @param jobLookbackDays      completed trips this recent are reviewed (default 7)
 * @param liveStoppedMinutes   the live map says «Detenido» after this long (default 15)
 */
@ConfigurationProperties(prefix = "tms.execution-review")
public record ExecutionReviewProperties(Integer longStopMinutes, Integer stationaryRadiusM, Double slowSpeedKph,
        Integer slowMinutes, Integer waitToleranceMinutes, Integer depotToleranceMinutes, Integer locationMismatchM,
        Integer defaultGeofenceM, Integer gpsGapMinutes, Boolean jobEnabled, Duration jobInterval,
        Integer jobBatchSize, Integer jobLookbackDays, Integer liveStoppedMinutes) {

    public ExecutionReviewProperties {
        ExecutionReviewAnalyzer.Thresholds base = ExecutionReviewAnalyzer.Thresholds.defaults();
        longStopMinutes = positive(longStopMinutes, base.longStopMinutes());
        stationaryRadiusM = positive(stationaryRadiusM, base.stationaryRadiusM());
        slowSpeedKph = slowSpeedKph == null || slowSpeedKph <= 0 ? base.slowSpeedKph() : slowSpeedKph;
        slowMinutes = positive(slowMinutes, base.slowMinutes());
        waitToleranceMinutes = nonNegative(waitToleranceMinutes, base.waitToleranceMinutes());
        depotToleranceMinutes = nonNegative(depotToleranceMinutes, base.depotToleranceMinutes());
        locationMismatchM = positive(locationMismatchM, base.locationMismatchM());
        defaultGeofenceM = positive(defaultGeofenceM, base.defaultGeofenceM());
        gpsGapMinutes = positive(gpsGapMinutes, base.gpsGapMinutes());
        jobEnabled = jobEnabled == null || jobEnabled;
        jobInterval = jobInterval == null || jobInterval.isNegative() || jobInterval.isZero()
                ? Duration.ofMinutes(5) : jobInterval;
        jobBatchSize = Math.min(500, positive(jobBatchSize, 50));
        jobLookbackDays = Math.min(92, positive(jobLookbackDays, 7));
        liveStoppedMinutes = positive(liveStoppedMinutes, base.longStopMinutes());
    }

    public ExecutionReviewAnalyzer.Thresholds thresholds() {
        return new ExecutionReviewAnalyzer.Thresholds(longStopMinutes, stationaryRadiusM, slowSpeedKph, slowMinutes,
                waitToleranceMinutes, depotToleranceMinutes, locationMismatchM, defaultGeofenceM, gpsGapMinutes,
                ExecutionReviewAnalyzer.Thresholds.defaults().minutesAtStopToCount());
    }

    private static int positive(Integer value, int fallback) {
        return value == null || value <= 0 ? fallback : value;
    }

    private static int nonNegative(Integer value, int fallback) {
        return value == null || value < 0 ? fallback : value;
    }
}
