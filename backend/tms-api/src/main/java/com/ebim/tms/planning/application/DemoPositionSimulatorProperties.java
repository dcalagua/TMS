package com.ebim.tms.planning.application;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The demo position simulator (ADR-033 section 6). <b>Off by default and fenced twice</b>: the
 * beans exist only under the Spring profile {@code demo}, and even there only with
 * {@code enabled=true}. A deployment that sets neither never loads a line of it.
 *
 * @param enabled         the second fence (default false)
 * @param interval        how often a pass runs (default 60 s - the tracking intake keeps one
 *                        point per {@code tms.tracking.min-interval} per trip, 60 s by default)
 * @param speedKph        the simulated cruising speed (default 35 km/h, urban distribution)
 * @param speedMultiplier time-lapse for a short demo: 5 makes a 30-minute leg last 6 (default 1)
 */
@ConfigurationProperties(prefix = "tms.demo.position-simulator")
public record DemoPositionSimulatorProperties(Boolean enabled, Duration interval, Double speedKph,
        Double speedMultiplier) {

    public DemoPositionSimulatorProperties {
        enabled = enabled != null && enabled;
        interval = interval == null || interval.isNegative() || interval.isZero() ? Duration.ofSeconds(60) : interval;
        speedKph = speedKph == null || speedKph <= 0 ? 35.0 : Math.min(speedKph, 120.0);
        speedMultiplier = speedMultiplier == null || speedMultiplier <= 0 ? 1.0 : Math.min(speedMultiplier, 60.0);
    }

    /** The speed the vehicle covers ground at, time-lapse included. */
    public double effectiveSpeedKph() {
        return speedKph * speedMultiplier;
    }
}
