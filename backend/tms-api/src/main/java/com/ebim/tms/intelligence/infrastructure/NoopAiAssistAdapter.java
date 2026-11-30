package com.ebim.tms.intelligence.infrastructure;

import com.ebim.tms.intelligence.application.AiAssistPort;
import com.ebim.tms.intelligence.application.AiAvailability;
import com.ebim.tms.intelligence.application.AiRequest;
import com.ebim.tms.intelligence.application.AiResult;
import org.springframework.stereotype.Component;

/**
 * The default model: none. Answers {@code DISABLED} to everything.
 *
 * <p>That the default is the null adapter is the decision, not a detail (the WMS lesson, kept): with
 * it as the default, the path without AI is the ordinary path - every test, every developer machine
 * and every installation that configured nothing walks it - instead of a rarely exercised
 * {@code catch}. Registered always, with no {@code @ConditionalOnMissingBean};
 * {@link AnthropicAiAssistAdapter} wins by {@code @Primary} when its condition holds.
 */
@Component
public class NoopAiAssistAdapter implements AiAssistPort {

    @Override
    public AiAvailability availability() {
        return AiAvailability.INSTALLATION_DISABLED;
    }

    @Override
    public String model() {
        return "none";
    }

    @Override
    public AiResult complete(AiRequest request) {
        return AiResult.disabled(AiAvailability.INSTALLATION_DISABLED.name());
    }
}
