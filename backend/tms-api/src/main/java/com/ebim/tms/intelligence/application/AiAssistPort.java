package com.ebim.tms.intelligence.application;

/**
 * The model behind AI assistance (ADR-030). One method, provider-neutral.
 *
 * <p>Implementations: {@code NoopAiAssistAdapter} - always registered, answers {@code DISABLED} - and
 * {@code AnthropicAiAssistAdapter}, which wins by {@code @Primary} when {@code tms.ai.enabled=true}.
 *
 * <p>Features never call this port directly: {@link AiAssistant} puts the company switch, the daily
 * budget, the usage ledger and the cache in front of it.
 */
public interface AiAssistPort {

    /**
     * Whether a call could succeed at all, as far as the installation goes: never
     * {@link AiAvailability#COMPANY_DISABLED}, which is the company's answer and not the port's.
     */
    AiAvailability availability();

    /** The model id calls are made with, for metering. */
    String model();

    /**
     * Sends the request. Gives the model <b>no tools</b>.
     *
     * <p>Never throws for a provider problem: a timeout, an HTTP error, a refusal or a truncated
     * answer comes back as the matching {@link AiOutcome}, with whatever usage the provider reported.
     */
    AiResult complete(AiRequest request);
}
