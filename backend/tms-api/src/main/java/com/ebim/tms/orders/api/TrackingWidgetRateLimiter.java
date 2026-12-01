package com.ebim.tms.orders.api;

import com.ebim.tms.orders.application.TrackingWidgetProperties;
import java.time.Clock;
import java.time.Duration;
import org.springframework.stereotype.Component;

/**
 * The in-memory brakes on the tracking widget lookup (V86, ADR-029 addendum 2), on top of the per-order
 * lockout the database keeps:
 *
 * <ul>
 *   <li>per client address, every lookup (10 a minute by default);</li>
 *   <li>per client address, lookups that found nothing (5 per ten minutes) - reaching it stops the address
 *       being answered at all until the window rolls, before any database work;</li>
 *   <li>per widget key, every lookup from every address (120 a minute) - what bounds a guesser spread over
 *       many addresses, at the accepted price that it can slow one shipper's widget down.</li>
 * </ul>
 *
 * <p>The windows and their memory bound are {@link PublicTrackingRateLimiter}'s: per instance, at most
 * {@link PublicTrackingRateLimiter#MAX_KEYS} keys a table, a new key refused when a table is full of live ones.
 */
@Component
public class TrackingWidgetRateLimiter {

    private static final Duration MINUTE = Duration.ofMinutes(1);
    private static final Duration TEN_MINUTES = Duration.ofMinutes(10);

    private final PublicTrackingRateLimiter.Windows requests;
    private final PublicTrackingRateLimiter.Windows misses;
    private final PublicTrackingRateLimiter.Windows perKey;
    private final int missLimit;

    public TrackingWidgetRateLimiter(TrackingWidgetProperties properties, Clock clock) {
        TrackingWidgetProperties.RateLimit limits = properties.rateLimit();
        this.requests = new PublicTrackingRateLimiter.Windows(clock, MINUTE, limits.lookupsPerMinute());
        this.misses = new PublicTrackingRateLimiter.Windows(clock, TEN_MINUTES, limits.missesPerTenMinutes());
        this.perKey = new PublicTrackingRateLimiter.Windows(clock, MINUTE, limits.lookupsPerKeyPerMinute());
        this.missLimit = limits.missesPerTenMinutes();
    }

    /** @return 0 when admitted, else the seconds until the caller may try again */
    public long admit(String client, String widgetKey) {
        long blocked = misses.waitIfAtLeast(client, missLimit);
        if (blocked > 0) {
            return blocked;
        }
        long wait = requests.acquire(client);
        if (wait > 0) {
            return wait;
        }
        return perKey.acquire(widgetKey);
    }

    /** One lookup from {@code client} that found nothing. */
    public void recordMiss(String client) {
        misses.acquire(client);
    }
}
