package com.ebim.tms.intelligence.infrastructure;

import com.ebim.tms.intelligence.application.AiProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Binds {@code tms.ai.*} (ADR-030). */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AiProperties.class)
public class AiConfig {
}
