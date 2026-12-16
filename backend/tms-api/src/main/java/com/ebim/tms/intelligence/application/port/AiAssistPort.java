package com.ebim.tms.intelligence.application.port;

import com.ebim.tms.intelligence.application.AiAssistant;
import com.ebim.tms.intelligence.application.AiConversationRequest;
import com.ebim.tms.intelligence.domain.AiAvailability;
import com.ebim.tms.intelligence.domain.AiOutcome;
import com.ebim.tms.intelligence.domain.AiRequest;
import com.ebim.tms.intelligence.domain.AiResult;
import com.ebim.tms.intelligence.domain.AiTurn;

/**
 * The model behind AI assistance (ADR-035). One method, provider-neutral.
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
     * Sends a single-shot request. Gives the model <b>no tools</b>.
     *
     * <p>Never throws for a provider problem: a timeout, an HTTP error, a refusal or a truncated
     * answer comes back as the matching {@link AiOutcome}, with whatever usage the provider reported.
     */
    AiResult complete(AiRequest request);

    /**
     * One turn of a tool-using conversation (ADR-035 addendum, "Pregúntale al TMS"): the model sees
     * the given <b>read-only</b> tools and either answers or asks for some of them to be run. The port
     * runs nothing itself; the caller executes the tools under the caller's own permissions and sends
     * the results back in the next turn.
     *
     * <p>Same promise as {@link #complete}: never throws for a provider problem. The default answers
     * {@code DISABLED}, so an adapter that offers no tool use (and every test double written before
     * this method existed) stays valid.
     */
    default AiTurn converse(AiConversationRequest request) {
        return AiTurn.disabled(availability() == AiAvailability.ENABLED
                ? AiAvailability.NOT_CONFIGURED.name() : availability().name());
    }
}
