package com.ebim.tms.intelligence.application;

/**
 * What the screen says about the AI part of an answer. Every value but {@link #GENERATED} means the
 * deterministic part is all there is, and the screen says why.
 */
public enum AiNarrationStatus {
    GENERATED,
    INSTALLATION_DISABLED,
    NOT_CONFIGURED,
    /** The operator switched this feature off ({@code tms.ai.features.<code>.enabled=false}). */
    FEATURE_DISABLED,
    COMPANY_DISABLED,
    BUDGET_EXHAUSTED,
    REFUSED,
    TRUNCATED,
    FAILED,
    /** Nothing to narrate: the rules found nothing, so no call was made. */
    NOTHING_TO_NARRATE;

    public static AiNarrationStatus of(AiResult result) {
        return switch (result.outcome()) {
            case OK -> GENERATED;
            case REFUSED -> REFUSED;
            case CUT_OFF -> TRUNCATED;
            case FAILED -> FAILED;
            case BUDGET_EXHAUSTED -> BUDGET_EXHAUSTED;
            case DISABLED -> of(result.reason());
        };
    }

    public static AiNarrationStatus of(AiAvailability availability) {
        return switch (availability) {
            case INSTALLATION_DISABLED -> INSTALLATION_DISABLED;
            case NOT_CONFIGURED -> NOT_CONFIGURED;
            case FEATURE_DISABLED -> FEATURE_DISABLED;
            case COMPANY_DISABLED -> COMPANY_DISABLED;
            case ENABLED -> GENERATED;
        };
    }

    private static AiNarrationStatus of(String disabledReason) {
        if (disabledReason == null) {
            return INSTALLATION_DISABLED;
        }
        try {
            return of(AiAvailability.valueOf(disabledReason));
        } catch (IllegalArgumentException unknown) {
            return INSTALLATION_DISABLED;
        }
    }
}
