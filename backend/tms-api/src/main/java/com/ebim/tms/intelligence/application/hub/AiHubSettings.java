package com.ebim.tms.intelligence.application.hub;

/**
 * The AI hub's per-company settings (V92): whether proactive AI alerts ring the bell, and the
 * assumptions behind «Valor generado». Both sit on {@code tms.company_settings}, apart from the
 * company profile form, and change only with {@code intelligence.settings:manage}.
 */
public record AiHubSettings(boolean proactiveAlerts, AiValueAssumptions assumptions) {

    public AiHubSettings {
        assumptions = assumptions == null ? AiValueAssumptions.defaults() : assumptions;
    }

    /** A company that never saved them: alerts on, every assumption at its default. */
    public static AiHubSettings defaults() {
        return new AiHubSettings(true, AiValueAssumptions.defaults());
    }
}
