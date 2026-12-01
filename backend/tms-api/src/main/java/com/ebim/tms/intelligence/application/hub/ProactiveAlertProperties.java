package com.ebim.tms.intelligence.application.hub;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code tms.ai.proactive.*} (ADR-035 addendum "AI hub"): the scheduled sweep that raises proactive
 * AI alerts. OFF by default, like every other job here; {@code POST /intelligence/hub/proactive/scan}
 * runs the same sweep for one company on request either way.
 *
 * @param enabled whether {@code ProactiveAiAlertJob} is registered
 * @param interval time between the end of one sweep and the start of the next
 */
@ConfigurationProperties(prefix = "tms.ai.proactive")
public record ProactiveAlertProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("10m") Duration interval) {

    public ProactiveAlertProperties {
        interval = interval == null || interval.isNegative() || interval.isZero() ? Duration.ofMinutes(10) : interval;
    }
}
