package com.ebim.tms.intelligence.application;

/** Why AI is or is not usable for a company, in the order the gates are checked. */
public enum AiAvailability {
    /** {@code tms.ai.enabled} is false: the installation does not use AI at all. */
    INSTALLATION_DISABLED,
    /** Enabled for the installation, but the provider is not configured (no API key). */
    NOT_CONFIGURED,
    /** Installation ready; this company has not switched AI on ({@code company_settings.ai_enabled}). */
    COMPANY_DISABLED,
    /** Both switches on and the provider configured. */
    ENABLED
}
