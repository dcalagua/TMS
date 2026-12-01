package com.ebim.tms.orders.application;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The bounds of the embeddable tracking widget, {@code tms.tracking-widget.*} (V86, ADR-029 addendum 2).
 * Every value limits how fast or how often four digits can be guessed, so each has a conservative default
 * here as well as in {@code application.yml}.
 *
 * @param linkLifetime how long the link a successful lookup hands out lives (30 minutes)
 * @param maxMissesPerOrder wrong values one order tolerates inside {@code missWindow} before it locks (5)
 * @param missWindow the window those misses are counted in (24 hours)
 * @param lockDuration how long a locked order refuses every lookup (24 hours)
 * @param minimumResponseTime every answer - found, not found, locked - takes at least this long, so the
 *     time it takes says nothing about which (400 ms; 0 turns the floor off)
 * @param rateLimit the in-memory brakes per address and per widget key
 */
@ConfigurationProperties(prefix = "tms.tracking-widget")
public record TrackingWidgetProperties(
        Duration linkLifetime,
        Integer maxMissesPerOrder,
        Duration missWindow,
        Duration lockDuration,
        Duration minimumResponseTime,
        RateLimit rateLimit) {

    public TrackingWidgetProperties {
        linkLifetime = positiveOr(linkLifetime, Duration.ofMinutes(30));
        maxMissesPerOrder = maxMissesPerOrder == null || maxMissesPerOrder < 1 ? 5 : maxMissesPerOrder;
        missWindow = positiveOr(missWindow, Duration.ofHours(24));
        lockDuration = positiveOr(lockDuration, Duration.ofHours(24));
        minimumResponseTime = minimumResponseTime == null || minimumResponseTime.isNegative()
                ? Duration.ofMillis(400) : minimumResponseTime;
        rateLimit = rateLimit == null ? RateLimit.DEFAULTS : rateLimit;
    }

    public static TrackingWidgetProperties defaults() {
        return new TrackingWidgetProperties(null, null, null, null, null, null);
    }

    /**
     * @param lookupsPerMinute per client address, every lookup (10)
     * @param missesPerTenMinutes per client address, lookups that found nothing; reaching it blocks the
     *     address for the rest of the ten minutes (5)
     * @param lookupsPerKeyPerMinute per widget key, from every address together (120): what caps a
     *     distributed guesser, at the price that it can also slow one shipper's widget down
     */
    public record RateLimit(Integer lookupsPerMinute, Integer missesPerTenMinutes, Integer lookupsPerKeyPerMinute) {

        static final RateLimit DEFAULTS = new RateLimit(null, null, null);

        public RateLimit {
            lookupsPerMinute = atLeastOne(lookupsPerMinute, 10);
            missesPerTenMinutes = atLeastOne(missesPerTenMinutes, 5);
            lookupsPerKeyPerMinute = atLeastOne(lookupsPerKeyPerMinute, 120);
        }

        private static int atLeastOne(Integer value, int fallback) {
            return value == null || value < 1 ? fallback : value;
        }
    }

    private static Duration positiveOr(Duration value, Duration fallback) {
        return value == null || value.isZero() || value.isNegative() ? fallback : value;
    }
}
