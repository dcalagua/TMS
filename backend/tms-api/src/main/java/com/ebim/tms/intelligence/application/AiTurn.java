package com.ebim.tms.intelligence.application;

import java.util.List;

/**
 * What one model turn returned (ADR-035 addendum).
 *
 * <p>With {@link AiOutcome#OK} it is either an <b>answer</b> ({@link #text} set, no calls) or a
 * <b>tool request</b> ({@link #toolCalls} non-empty, {@link #providerTurn} set to replay). Any
 * other outcome carries neither, and no tool of that turn is ever run: a refused or truncated
 * turn can hold a half-written call.
 *
 * @param providerTurn the assistant turn in the adapter's own form, opaque to the application
 */
public record AiTurn(
        AiOutcome outcome,
        String text,
        List<AiToolCall> toolCalls,
        Object providerTurn,
        String model,
        long inputTokens,
        long outputTokens,
        String reason) {

    public AiTurn {
        toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
    }

    public static AiTurn answer(String text, String model, long inputTokens, long outputTokens) {
        return new AiTurn(AiOutcome.OK, text, List.of(), null, model, inputTokens, outputTokens, null);
    }

    public static AiTurn toolUse(List<AiToolCall> calls, Object providerTurn, String model, long inputTokens,
            long outputTokens) {
        if (calls == null || calls.isEmpty()) {
            throw new IllegalArgumentException("a tool-use turn needs at least one call");
        }
        return new AiTurn(AiOutcome.OK, null, calls, providerTurn, model, inputTokens, outputTokens, null);
    }

    public static AiTurn notOk(AiOutcome outcome, String model, long inputTokens, long outputTokens, String reason) {
        if (outcome == AiOutcome.OK) {
            throw new IllegalArgumentException("use answer(...) or toolUse(...) for a usable turn");
        }
        return new AiTurn(outcome, null, List.of(), null, model, inputTokens, outputTokens, reason);
    }

    public static AiTurn disabled(String reason) {
        return new AiTurn(AiOutcome.DISABLED, null, List.of(), null, null, 0, 0, reason);
    }

    public boolean isOk() {
        return outcome == AiOutcome.OK;
    }

    public boolean wantsTools() {
        return isOk() && !toolCalls.isEmpty();
    }

    public long totalTokens() {
        return inputTokens + outputTokens;
    }

    /** The same outcome as a single-shot {@link AiResult}, so the status mapping is shared. */
    public AiResult asResult() {
        if (isOk()) {
            return AiResult.ok(text == null ? "" : text, model, inputTokens, outputTokens);
        }
        if (outcome == AiOutcome.DISABLED) {
            return AiResult.disabled(reason);
        }
        return AiResult.notOk(outcome, model, inputTokens, outputTokens, reason);
    }

    @Override
    public String toString() {
        return "AiTurn[outcome=" + outcome + ", calls=" + toolCalls.size() + ", in=" + inputTokens + ", out="
                + outputTokens + ", reason=" + reason + "]";
    }
}
