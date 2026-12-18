package com.ebim.tms.intelligence.application.delayrisk;

import com.ebim.tms.intelligence.domain.delayrisk.DelayRiskFeature;
import com.ebim.tms.intelligence.domain.delayrisk.DelayRiskModel;
import com.ebim.tms.planning.application.StopPunctualityService.PunctualityStop;
import java.time.Duration;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * The feature values of one stop, built the same way for a served stop (to learn) and for a stop
 * still ahead (to predict) - which is what makes the history say something about the future.
 *
 * <p>The "now" of a served stop is the moment the vehicle left the previous stop: its running delay
 * is that departure against the plan, its incidents those open on arrival. For a stop still ahead
 * the caller passes the trip's running delay and open incidents as they are now.
 *
 * @param values         feature -> value key (absent when the fact is unknown, e.g. no route)
 * @param labels         feature -> what a person calls the value (carrier name, zone name), when known
 * @param slackMinutes   window end minus projected arrival; null without a stamped ETA or a window
 * @param runningDelayMinutes how late the trip runs against its plan; null when unknown
 * @param incidents      open incidents on the trip
 * @param legRatio       the destination's historical actual/planned leg ratio, or null
 */
public record StopFeatures(
        Map<DelayRiskFeature, String> values,
        Map<DelayRiskFeature, String> labels,
        Long slackMinutes,
        Long runningDelayMinutes,
        int incidents,
        Double legRatio) {

    public StopFeatures {
        values = Collections.unmodifiableMap(new EnumMap<>(values.isEmpty()
                ? new EnumMap<>(DelayRiskFeature.class) : values));
        labels = Collections.unmodifiableMap(new EnumMap<>(labels.isEmpty()
                ? new EnumMap<>(DelayRiskFeature.class) : labels));
    }

    // --- bucket edges, in minutes or as ratios -----------------------------------------------

    static final long SLACK_TIGHT = 15;
    static final long SLACK_MODERATE = 60;
    static final long DELAY_ON_TIME = 5;
    static final long DELAY_SLIGHT = 20;
    static final long DELAY_LATE = 60;
    static final double RATIO_FASTER = 0.95;
    static final double RATIO_AS_PLANNED = 1.10;
    static final double RATIO_SLOWER = 1.30;
    /** A destination's ratio is trusted from this many measured legs. */
    static final int MIN_LEGS_FOR_RATIO = 3;

    /** A served stop, as it stood when the vehicle left the previous stop. */
    public static StopFeatures ofServed(PunctualityStop stop, DelayRiskModel.SegmentStats destination) {
        Long runningDelay = minutesBetween(stop.previousPlannedDepartureAt(), stop.previousActualDepartureAt());
        return of(stop, runningDelay, stop.incidents(), destination);
    }

    /**
     * A stop with the given running delay and incidents. The projected arrival is the stamped ETA
     * pushed by the running delay (never pulled earlier than the ETA: a trip ahead of plan still
     * waits for nothing it has not reached).
     */
    public static StopFeatures of(PunctualityStop stop, Long runningDelayMinutes, int incidents,
            DelayRiskModel.SegmentStats destination) {
        Map<DelayRiskFeature, String> values = new EnumMap<>(DelayRiskFeature.class);
        Map<DelayRiskFeature, String> labels = new EnumMap<>(DelayRiskFeature.class);

        String carrier = stop.carrierKey();
        if (carrier != null) {
            values.put(DelayRiskFeature.CARRIER, carrier);
            putLabel(labels, DelayRiskFeature.CARRIER, stop.carrierName());
            String zone = zoneKey(stop);
            if (zone != null) {
                values.put(DelayRiskFeature.CARRIER_ZONE, carrier + "|" + zone);
                putLabel(labels, DelayRiskFeature.CARRIER_ZONE, zoneLabel(stop));
            }
        }
        if (stop.destinationId() != null) {
            values.put(DelayRiskFeature.DESTINATION, stop.destinationId().toString());
            putLabel(labels, DelayRiskFeature.DESTINATION,
                    stop.destinationName() != null ? stop.destinationName() : stop.destinationCode());
        }
        if (stop.routeId() != null) {
            values.put(DelayRiskFeature.ROUTE, stop.routeId().toString());
            putLabel(labels, DelayRiskFeature.ROUTE, stop.routeCode());
        }
        if (stop.vehicleTypeId() != null) {
            values.put(DelayRiskFeature.VEHICLE_TYPE, stop.vehicleTypeId().toString());
            putLabel(labels, DelayRiskFeature.VEHICLE_TYPE, stop.vehicleTypeCode());
        }
        if (stop.planningDate() != null) {
            values.put(DelayRiskFeature.WEEKDAY, stop.planningDate().getDayOfWeek().name());
        } else if (stop.windowEndAt() != null) {
            values.put(DelayRiskFeature.WEEKDAY, stop.windowEndAt().getDayOfWeek().name());
        }
        if (stop.windowEnd() != null) {
            values.put(DelayRiskFeature.HOUR_BUCKET, hourBucket(stop.windowEnd()));
        }

        Long slack = null;
        if (stop.etaArrivalAt() != null && stop.windowEndAt() != null) {
            long push = runningDelayMinutes == null ? 0 : Math.max(0, runningDelayMinutes);
            OffsetDateTime projected = stop.etaArrivalAt().plusMinutes(push);
            slack = Duration.between(projected, stop.windowEndAt()).toMinutes();
        }
        values.put(DelayRiskFeature.PLAN_SLACK, slackBucket(slack));
        values.put(DelayRiskFeature.RUNNING_DELAY, delayBucket(runningDelayMinutes));
        values.put(DelayRiskFeature.OPEN_INCIDENTS, incidents > 0 ? "SOME" : "NONE");

        Double ratio = destination != null && destination.legs() >= MIN_LEGS_FOR_RATIO ? destination.legRatio() : null;
        values.put(DelayRiskFeature.LEG_SLOWNESS, ratioBucket(ratio));
        if (stop.destinationName() != null) {
            labels.put(DelayRiskFeature.LEG_SLOWNESS, stop.destinationName());
        }
        return new StopFeatures(values, labels, slack, runningDelayMinutes, incidents, ratio);
    }

    /** The route's zone when the trip follows a route that has one, else the destination itself. */
    static String zoneKey(PunctualityStop stop) {
        if (stop.zoneId() != null) {
            return "Z:" + stop.zoneId();
        }
        return stop.destinationId() == null ? null : "D:" + stop.destinationId();
    }

    private static String zoneLabel(PunctualityStop stop) {
        if (stop.zoneId() != null) {
            return stop.zoneName();
        }
        return stop.destinationName() != null ? stop.destinationName() : stop.destinationCode();
    }

    static String hourBucket(LocalTime windowEnd) {
        int hour = windowEnd.getHour();
        if (hour < 10) {
            return "BEFORE_10";
        }
        if (hour < 13) {
            return "10_TO_13";
        }
        return hour < 16 ? "13_TO_16" : "AFTER_16";
    }

    static String slackBucket(Long slack) {
        if (slack == null) {
            return "UNKNOWN";
        }
        if (slack < 0) {
            return "PROJECTED_LATE";
        }
        if (slack < SLACK_TIGHT) {
            return "TIGHT";
        }
        return slack < SLACK_MODERATE ? "MODERATE" : "AMPLE";
    }

    static String delayBucket(Long delay) {
        if (delay == null) {
            return "UNKNOWN";
        }
        if (delay <= DELAY_ON_TIME) {
            return "ON_TIME";
        }
        if (delay <= DELAY_SLIGHT) {
            return "SLIGHT";
        }
        return delay <= DELAY_LATE ? "LATE" : "VERY_LATE";
    }

    static String ratioBucket(Double ratio) {
        if (ratio == null) {
            return "UNKNOWN";
        }
        if (ratio < RATIO_FASTER) {
            return "FASTER";
        }
        if (ratio <= RATIO_AS_PLANNED) {
            return "AS_PLANNED";
        }
        return ratio <= RATIO_SLOWER ? "SLOWER" : "MUCH_SLOWER";
    }

    static Long minutesBetween(OffsetDateTime planned, OffsetDateTime actual) {
        return planned == null || actual == null ? null : Duration.between(planned, actual).toMinutes();
    }

    private static void putLabel(Map<DelayRiskFeature, String> labels, DelayRiskFeature feature, String label) {
        if (label != null && !label.isBlank()) {
            labels.put(feature, label);
        }
    }
}
