package com.ebim.tms.ai.application.port;

import com.ebim.tms.shared.reference.StopSequenceAdvisorPort.AdviceFailedException;
import com.ebim.tms.shared.reference.StopSequenceAdvisorPort.StopSequenceAdvice;

/**
 * A language model that proposes a visiting order (ADR-030). The application builds the prompt and
 * owns the rules; an implementation only carries it to a model and brings a sequence back. Today
 * the one implementation is {@code infrastructure.AnthropicStopSequenceModel}; another vendor is
 * another implementation and no change to {@code application}.
 */
public interface StopSequenceModelPort {

    /** Whether a model is configured at all (an API key is set). Says nothing about whether it is valid. */
    boolean configured();

    /**
     * One call to the model with this system prompt and this user message.
     *
     * @return the proposed sequence, its rationale, the model that answered and the tokens it cost;
     *     the sequence is returned as the model gave it - the caller validates it
     * @throws AdviceFailedException when the model could not be reached, refused, ran out of tokens
     *     or gave no usable answer, carrying the tokens the call cost (zero when it never answered)
     * @throws IllegalStateException when called while {@link #configured()} is false
     */
    StopSequenceAdvice propose(String systemPrompt, String userMessage);
}
