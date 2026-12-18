package com.ebim.tms.intelligence.domain;

/**
 * What came back. {@link #text} is set only when {@link #outcome} is {@link AiOutcome#OK}.
 *
 * @param reason a short machine reason for a non-OK outcome ({@code COMPANY_DISABLED},
 *     {@code RateLimitException}, ...) - never provider response text
 * @param cached served from the in-memory cache: no call, no tokens
 */
public record AiResult(
        AiOutcome outcome,
        String text,
        String model,
        long inputTokens,
        long outputTokens,
        String reason,
        boolean cached) {

    public static AiResult ok(String text, String model, long inputTokens, long outputTokens) {
        return new AiResult(AiOutcome.OK, text, model, inputTokens, outputTokens, null, false);
    }

    public static AiResult notOk(AiOutcome outcome, String model, long inputTokens, long outputTokens, String reason) {
        if (outcome == AiOutcome.OK) {
            throw new IllegalArgumentException("use ok(...) for a usable answer");
        }
        return new AiResult(outcome, null, model, inputTokens, outputTokens, reason, false);
    }

    public static AiResult disabled(String reason) {
        return new AiResult(AiOutcome.DISABLED, null, null, 0, 0, reason, false);
    }

    public boolean isOk() {
        return outcome == AiOutcome.OK;
    }

    public long totalTokens() {
        return inputTokens + outputTokens;
    }

    public AiResult asCached() {
        return new AiResult(outcome, text, model, 0, 0, reason, true);
    }

    @Override
    public String toString() {
        return "AiResult[outcome=" + outcome + ", model=" + model + ", in=" + inputTokens + ", out=" + outputTokens
                + ", reason=" + reason + ", cached=" + cached + "]";
    }
}
