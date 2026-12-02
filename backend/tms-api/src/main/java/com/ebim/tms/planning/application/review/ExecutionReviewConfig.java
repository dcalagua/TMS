package com.ebim.tms.planning.application.review;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Registers {@link ExecutionReviewProperties} (ADR-047). */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ExecutionReviewProperties.class)
public class ExecutionReviewConfig {
}
