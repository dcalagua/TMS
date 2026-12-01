package com.ebim.tms.intelligence.infrastructure;

import com.ebim.tms.intelligence.application.AiProperties;
import com.ebim.tms.intelligence.application.ask.AskTmsProperties;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskProperties;
import com.ebim.tms.intelligence.application.hub.ProactiveAlertProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Binds {@code tms.ai.*} (ADR-035), {@code tms.ai.ask.*} (its addendum) and {@code tms.delay-risk.*}
 * (ADR-036) and {@code tms.ai.proactive.*} (ADR-035 addendum "AI hub").
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({AiProperties.class, AskTmsProperties.class, DelayRiskProperties.class,
        ProactiveAlertProperties.class})
public class AiConfig {
}
