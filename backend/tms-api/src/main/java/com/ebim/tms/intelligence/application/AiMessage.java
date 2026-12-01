package com.ebim.tms.intelligence.application;

import java.util.List;
import java.util.Objects;

/**
 * One message of a tool-using conversation (ADR-035 addendum). Provider-neutral, except that an
 * assistant turn produced by the provider is carried <em>opaquely</em>: it holds thinking blocks
 * and tool-use blocks that must be sent back exactly as received, and only the adapter that made it
 * knows their shape.
 *
 * <p>{@code toString} never prints content: questions and tool results are tenant data.
 */
public sealed interface AiMessage {

    static AiMessage user(String text) {
        return new UserText(text);
    }

    static AiMessage assistant(String text) {
        return new AssistantText(text);
    }

    /** A user turn of plain text: the question, or an earlier question replayed from the client. */
    record UserText(String text) implements AiMessage {
        public UserText {
            Objects.requireNonNull(text, "text");
        }

        @Override
        public String toString() {
            return "UserText[" + text.length() + " chars]";
        }
    }

    /** An earlier answer replayed from the client's history: text only, no tool blocks. */
    record AssistantText(String text) implements AiMessage {
        public AssistantText {
            Objects.requireNonNull(text, "text");
        }

        @Override
        public String toString() {
            return "AssistantText[" + text.length() + " chars]";
        }
    }

    /**
     * An assistant turn exactly as the provider returned it (thinking + tool use), replayed
     * unchanged on the next request. {@code providerTurn} is whatever the adapter put in
     * {@link AiTurn#providerTurn()}.
     */
    record ProviderTurn(Object providerTurn) implements AiMessage {
        public ProviderTurn {
            Objects.requireNonNull(providerTurn, "providerTurn");
        }

        @Override
        public String toString() {
            return "ProviderTurn";
        }
    }

    /** Every tool result of one turn, in one user message. */
    record ToolResults(List<AiToolResult> results) implements AiMessage {
        public ToolResults {
            results = List.copyOf(results);
            if (results.isEmpty()) {
                throw new IllegalArgumentException("a tool-results message needs at least one result");
            }
        }

        @Override
        public String toString() {
            return "ToolResults[" + results.size() + "]";
        }
    }
}
