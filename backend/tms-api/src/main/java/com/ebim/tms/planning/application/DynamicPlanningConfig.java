package com.ebim.tms.planning.application;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Registers {@link DynamicPlanningProperties} (ADR-037). */
@Configuration
@EnableConfigurationProperties(DynamicPlanningProperties.class)
public class DynamicPlanningConfig {
}
