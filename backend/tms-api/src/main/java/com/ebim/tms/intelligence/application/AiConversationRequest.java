package com.ebim.tms.intelligence.application;

import com.ebim.tms.intelligence.domain.AiEffort;
import com.ebim.tms.intelligence.domain.AiFeatures;
import com.ebim.tms.intelligence.domain.AiMessage;
import com.ebim.tms.intelligence.domain.AiToolDefinition;
import java.util.List;
import java.util.Objects;

/**
 * One model turn of a tool-using conversation (ADR-035 addendum). The loop that runs tools and
 * sends their results back lives in the feature (application layer), not in the adapter: the
 * adapter makes one call and says what came back. That keeps the loop provider-neutral and testable
 * without an SDK, and keeps every turn behind {@link AiAssistant}'s gates and ledger.
 *
 * @param feature metering code ({@link AiFeatures})
 * @param systemPrompt the instructions; never logged
 * @param messages the conversation so far, starting with a user message
 * @param tools the read-only tools this caller may use; may be empty
 * @param toolsAllowed false = the model must answer now ({@code tool_choice: none}); used for the
 *     last permitted turn, so a capped loop still ends with words rather than a dangling call
 * @param effort thinking depth; {@code null} = the installation default
 * @param maxOutputTokens output ceiling of this turn; {@code null} = {@code tms.ai.max-output-tokens}
 */
public record AiConversationRequest(
        String feature,
        String systemPrompt,
        List<AiMessage> messages,
        List<AiToolDefinition> tools,
        boolean toolsAllowed,
        AiEffort effort,
        Integer maxOutputTokens) {

    public AiConversationRequest {
        if (!AiFeatures.isValid(feature)) {
            throw new IllegalArgumentException("invalid AI feature code: " + feature);
        }
        Objects.requireNonNull(systemPrompt, "systemPrompt");
        messages = List.copyOf(messages);
        if (messages.isEmpty() || !(messages.get(0) instanceof AiMessage.UserText)) {
            throw new IllegalArgumentException("a conversation starts with a user message");
        }
        tools = tools == null ? List.of() : List.copyOf(tools);
    }

    @Override
    public String toString() {
        return "AiConversationRequest[feature=" + feature + ", messages=" + messages.size() + ", tools="
                + tools.size() + ", toolsAllowed=" + toolsAllowed + "]";
    }
}
