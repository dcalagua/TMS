package com.ebim.tms.intelligence.application;

import java.util.Locale;

/** How hard the model thinks before answering (the API's {@code output_config.effort}). */
public enum AiEffort {
    LOW, MEDIUM, HIGH, XHIGH, MAX;

    /** Lenient parse for configuration: an unknown or blank value falls back to {@code fallback}. */
    public static AiEffort parse(String value, AiEffort fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return fallback;
        }
    }
}
