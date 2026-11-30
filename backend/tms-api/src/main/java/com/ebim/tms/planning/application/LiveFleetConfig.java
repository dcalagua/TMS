package com.ebim.tms.planning.application;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * The live fleet map's settings (ADR-033). The simulator's settings bind here too so a typo in
 * them fails at startup; binding them loads no simulator - {@link DemoPositionSimulator} exists only
 * under the {@code demo} profile with {@code enabled=true}.
 */
@Configuration
@EnableConfigurationProperties({LiveFleetProperties.class, DemoPositionSimulatorProperties.class})
public class LiveFleetConfig {
}
