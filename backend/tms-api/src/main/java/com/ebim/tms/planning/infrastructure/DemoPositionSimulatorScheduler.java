package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.application.DemoPositionSimulator;
import java.util.Arrays;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs the demo position simulator (ADR-033 section 6) on a fixed delay. Same two fences as the
 * simulator ({@code demo} profile and {@code enabled=true}), plus a third: if the {@code prod}
 * profile is also active it logs an error and never runs, unless
 * {@code tms.demo.position-simulator.allow-on-production-profile=true} says so explicitly - the
 * QAS demo environment runs the {@code prod} profile, and a demo there takes three deliberate
 * switches, none of which a production deployment has.
 */
@Component
@Profile("demo")
@ConditionalOnProperty(prefix = "tms.demo.position-simulator", name = "enabled", havingValue = "true")
public class DemoPositionSimulatorScheduler {

    private static final Logger log = LoggerFactory.getLogger(DemoPositionSimulatorScheduler.class);

    private static final Set<String> PRODUCTION_PROFILES = Set.of("prod", "production");

    private final DemoPositionSimulator simulator;
    private final boolean refused;

    public DemoPositionSimulatorScheduler(DemoPositionSimulator simulator, Environment environment,
            @Value("${tms.demo.position-simulator.allow-on-production-profile:false}") boolean allowOnProduction) {
        this.simulator = simulator;
        boolean production = Arrays.stream(environment.getActiveProfiles()).anyMatch(PRODUCTION_PROFILES::contains);
        this.refused = production && !allowOnProduction;
        if (refused) {
            log.error("The demo position simulator is enabled together with a production profile {}; it will NOT run."
                    + " Set tms.demo.position-simulator.allow-on-production-profile=true only on a demo environment.",
                    Arrays.toString(environment.getActiveProfiles()));
        } else if (production) {
            log.warn("The demo position simulator runs on a production profile {} because allow-on-production-profile"
                    + " is true. This writes simulated positions.", Arrays.toString(environment.getActiveProfiles()));
        }
    }

    @Scheduled(
            fixedDelayString = "${tms.demo.position-simulator.interval:60s}",
            initialDelayString = "${tms.demo.position-simulator.interval:60s}")
    public void tick() {
        if (refused) {
            return;
        }
        try {
            int recorded = simulator.simulateAll();
            log.debug("Demo position simulator: {} position(s) recorded", recorded);
        } catch (RuntimeException failure) {
            log.warn("A demo position simulator pass failed; the next pass retries", failure);
        }
    }
}
