package com.ebim.tms.planning.application;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * The fleet simulator's bounds (ADR-040), {@code tms.planning.fleet-simulation.*}. Every value has a
 * default, so a deployment that configures nothing still simulates - inside a hard runtime cap.
 *
 * @param maxScenarios         scenarios one request may ask for, the baseline included (default 8,
 *                             at most 12)
 * @param totalBudget          wall-clock budget for the whole simulation (default 60 s, at most
 *                             5 min). Split across the scenarios as each search's ceiling; a
 *                             scenario still running at the budget plus a short grace is reported
 *                             {@code TIMED_OUT} rather than waited for
 * @param parallelism          scenarios solved at once (default 2). Each search is single-threaded
 *                             and seeded, so running them side by side changes no answer
 * @param minScenarioTimeLimit the floor of one scenario's search ceiling (default 3 s)
 * @param maxFleetSize         the largest fleet a scenario may ask for (default 200)
 */
@ConfigurationProperties(prefix = "tms.planning.fleet-simulation")
public record FleetSimulationProperties(Integer maxScenarios, Duration totalBudget, Integer parallelism,
        Duration minScenarioTimeLimit, Integer maxFleetSize) {

    public static final int DEFAULT_MAX_SCENARIOS = 8;
    public static final Duration DEFAULT_TOTAL_BUDGET = Duration.ofSeconds(60);
    public static final int DEFAULT_PARALLELISM = 2;
    public static final Duration DEFAULT_MIN_SCENARIO_TIME_LIMIT = Duration.ofSeconds(3);
    public static final int DEFAULT_MAX_FLEET_SIZE = 200;

    public FleetSimulationProperties {
        maxScenarios = maxScenarios == null || maxScenarios <= 0 ? DEFAULT_MAX_SCENARIOS : Math.min(maxScenarios, 12);
        totalBudget = totalBudget == null || totalBudget.isNegative() || totalBudget.isZero()
                ? DEFAULT_TOTAL_BUDGET
                : (totalBudget.compareTo(Duration.ofMinutes(5)) > 0 ? Duration.ofMinutes(5) : totalBudget);
        parallelism = parallelism == null || parallelism <= 0 ? DEFAULT_PARALLELISM : Math.min(parallelism, 8);
        minScenarioTimeLimit = minScenarioTimeLimit == null || minScenarioTimeLimit.isNegative()
                || minScenarioTimeLimit.isZero() ? DEFAULT_MIN_SCENARIO_TIME_LIMIT : minScenarioTimeLimit;
        maxFleetSize = maxFleetSize == null || maxFleetSize <= 0 ? DEFAULT_MAX_FLEET_SIZE : maxFleetSize;
    }

    public static FleetSimulationProperties defaults() {
        return new FleetSimulationProperties(null, null, null, null, null);
    }

    /** Registers the properties. */
    @Configuration
    @EnableConfigurationProperties(FleetSimulationProperties.class)
    public static class Registration {
    }
}
