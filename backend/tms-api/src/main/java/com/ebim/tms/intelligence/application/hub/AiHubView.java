package com.ebim.tms.intelligence.application.hub;

import com.ebim.tms.intelligence.application.AiAvailability;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * {@code GET /intelligence/hub} (ADR-035 addendum "AI hub"): every AI capability of TMS for this
 * company - where it lives, whether it is on and why, how much it was used - and the usage against
 * the budget. Read-only; nothing here calls a model.
 *
 * @param availability the AI switches' verdict for the company (installation, key, company)
 * @param capabilities in the order the hub shows them
 * @param featureSwitches the operator's per-feature kill switches, every model feature listed
 */
public record AiHubView(
        OffsetDateTime generatedAt,
        AiAvailability availability,
        boolean installationEnabled,
        boolean companyEnabled,
        String model,
        List<Capability> capabilities,
        Usage usage,
        Proactive proactive,
        List<FeatureSwitch> featureSwitches) {

    public AiHubView {
        capabilities = List.copyOf(capabilities);
        featureSwitches = featureSwitches == null ? List.of() : List.copyOf(featureSwitches);
    }

    /**
     * The operator's kill switch of one model feature ({@code tms.ai.features.<code>.enabled}, ADR-035
     * addendum "Evals and kill switches"). Read-only here: it is configuration of the deployment, not a
     * company setting.
     *
     * @param feature the metering code ({@code AiFeatures})
     * @param enabled false: switched off for every company until the operator turns it back on
     * @param property the configuration property that switches it
     */
    public record FeatureSwitch(String feature, boolean enabled, String property) {

        public static String property(String feature) {
            return "tms.ai.features." + feature.toLowerCase(java.util.Locale.ROOT).replace('_', '-') + ".enabled";
        }
    }

    /**
     * One AI capability.
     *
     * @param code CONTROL_TOWER_COPILOT, DISCREPANCY_EXPLAINER, ASK_TMS, DOCUMENT_READER, ORDER_INTAKE,
     *     DRIVER_ASSISTANT, ADDRESS_NORMALIZER, ROUTE_STOP_ASSISTANT, DELAY_RISK, ROUTE_OPTIMIZATION,
     *     PROACTIVE_ALERTS
     * @param kind LANGUAGE_MODEL (needs the AI switches and spends tokens), STATISTICAL (a model fitted
     *     from the company's history, no tokens) or ALGORITHM (deterministic, no tokens)
     * @param feature the {@code tms.ai_usage.feature} it is metered under, or null when it spends no tokens
     * @param on whether it works for this company now
     * @param reason why: ENABLED, INSTALLATION_DISABLED, NOT_CONFIGURED, FEATURE_DISABLED (the operator's
     *     kill switch), COMPANY_DISABLED, ALWAYS_ON,
     *     HISTORY, RULE, PROACTIVE_ON, PROACTIVE_OFF
     * @param link the screen where it lives, or null (ASK_TMS opens from the top bar; DRIVER_ASSISTANT is
     *     in the carrier portal)
     * @param accessible whether this caller holds the permissions its screen needs
     * @param lastUsedAt the newest metered call, the model's fit, or the newest optimised day
     * @param callsThisMonth metered calls this calendar month (company zone); null when not metered
     * @param detail further facts for the card (model sample size, optimised trips, ...)
     */
    public record Capability(
            String code,
            String kind,
            String feature,
            boolean on,
            String reason,
            String link,
            boolean accessible,
            Instant lastUsedAt,
            Long callsThisMonth,
            Long okCallsThisMonth,
            Long tokensThisMonth,
            Map<String, Object> detail) {

        public Capability {
            detail = detail == null ? Map.of() : java.util.Collections.unmodifiableMap(
                    new java.util.LinkedHashMap<>(detail));
        }
    }

    /**
     * @param dailyTokenBudget per company and UTC day; 0 = no ceiling
     * @param costPerMillionTokens the company's assumption, or null (no estimate)
     * @param estimatedCostToday tokens today ÷ 1 000 000 × the price, or null
     */
    public record Usage(
            long dailyTokenBudget,
            long tokensUsedToday,
            long tokensThisMonth,
            long callsThisMonth,
            List<FeatureUsage> byFeatureToday,
            List<FeatureUsage> byFeatureThisMonth,
            BigDecimal costPerMillionTokens,
            String costCurrency,
            BigDecimal estimatedCostToday,
            BigDecimal estimatedCostThisMonth) {

        public Usage {
            byFeatureToday = List.copyOf(byFeatureToday);
            byFeatureThisMonth = List.copyOf(byFeatureThisMonth);
        }
    }

    public record FeatureUsage(String feature, long calls, long okCalls, long tokens) {
    }

    /**
     * @param enabled the company's switch (V90)
     * @param scheduled whether the installation runs the sweep ({@code tms.ai.proactive.enabled})
     * @param intervalMinutes between sweeps when scheduled
     */
    public record Proactive(boolean enabled, boolean scheduled, long intervalMinutes) {
    }
}
