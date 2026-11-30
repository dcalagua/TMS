package com.ebim.tms.intelligence.infrastructure;

import com.ebim.tms.intelligence.application.AiProperties;
import com.ebim.tms.intelligence.application.ask.AskTmsProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Binds {@code tms.ai.*} (ADR-035) and {@code tms.ai.ask.*} (its addendum). */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({AiProperties.class, AskTmsProperties.class})
public class AiConfig {
}
