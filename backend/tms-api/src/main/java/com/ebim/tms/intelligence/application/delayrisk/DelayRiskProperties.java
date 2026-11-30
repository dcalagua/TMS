package com.ebim.tms.intelligence.application.delayrisk;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code tms.delay-risk.*} (ADR-036). Every default is the safe one: the scheduled fit is off, the
 * history read is bounded, and a model needs a real sample before it is trusted over the rule.
 *
 * @param minSamples        served stops a fitted model needs before its predictions are labelled
 *                          HISTORY; below it the rule answers
 * @param factorMinSupport  stops a feature value needs before it is named as a "why"
 * @param priorStrength     pseudo-observations of the company's base rate every value starts with
 * @param mediumFrom        probability from which a stop is MEDIUM
 * @param highFrom          probability from which a stop is HIGH
 * @param maxTrips          trips scored per request
 * @param fit               the fitting job
 */
@ConfigurationProperties(prefix = "tms.delay-risk")
public record DelayRiskProperties(
        @DefaultValue("30") int minSamples,
        @DefaultValue("5") int factorMinSupport,
        @DefaultValue("8") double priorStrength,
        @DefaultValue("0.30") double mediumFrom,
        @DefaultValue("0.60") double highFrom,
        @DefaultValue("500") int maxTrips,
        @DefaultValue Fit fit) {

    public DelayRiskProperties {
        minSamples = Math.max(1, minSamples);
        factorMinSupport = Math.max(1, factorMinSupport);
        priorStrength = priorStrength <= 0 ? 8 : priorStrength;
        mediumFrom = mediumFrom <= 0 || mediumFrom >= 1 ? 0.30 : mediumFrom;
        highFrom = highFrom <= mediumFrom || highFrom >= 1 ? Math.max(0.60, mediumFrom + 0.1) : highFrom;
        maxTrips = maxTrips <= 0 ? 500 : maxTrips;
        fit = fit == null ? new Fit(false, "0 30 3 * * *", 120, 50_000) : fit;
    }

    public static DelayRiskProperties defaults() {
        return new DelayRiskProperties(30, 5, 8, 0.30, 0.60, 500, null);
    }

    public DelayRiskPredictor.Settings settings() {
        return new DelayRiskPredictor.Settings(minSamples, factorMinSupport, mediumFrom, highFrom, 3);
    }

    /**
     * @param enabled         the nightly fit of every company with recent trips; OFF by default - a fit
     *                        on request ({@code POST /intelligence/delay-risk/fit}) works either way
     * @param cron            when the nightly fit runs (server zone)
     * @param lookbackDays    planning days of history a fit reads
     * @param maxObservations served stops a fit reads at most (newest window, oldest first)
     */
    public record Fit(
            @DefaultValue("false") boolean enabled,
            @DefaultValue("0 30 3 * * *") String cron,
            @DefaultValue("120") int lookbackDays,
            @DefaultValue("50000") int maxObservations) {

        public Fit {
            cron = cron == null || cron.isBlank() ? "0 30 3 * * *" : cron;
            lookbackDays = lookbackDays <= 0 ? 120 : Math.min(lookbackDays, 730);
            maxObservations = maxObservations <= 0 ? 50_000 : Math.min(maxObservations, 500_000);
        }
    }
}
