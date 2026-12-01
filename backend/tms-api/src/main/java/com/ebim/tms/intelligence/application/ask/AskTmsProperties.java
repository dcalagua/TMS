package com.ebim.tms.intelligence.application.ask;

import com.ebim.tms.intelligence.application.AiEffort;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code tms.ai.ask.*}: the bounds of one «Pregúntale al TMS» question (ADR-035 addendum). The
 * installation and company switches and the daily budget are the core's ({@code tms.ai.*}); these
 * only keep one question from running away.
 *
 * @param maxIterations model turns per question, tool turns included; the last permitted turn is
 *     always sent with {@code tool_choice: none}, so a capped question still ends with an answer
 * @param maxTokensPerQuestion input + output over every turn of one question; once reached, the
 *     next turn is the forced final answer
 * @param maxOutputTokens output ceiling of each turn
 * @param effort thinking depth of each turn
 * @param maxDuration wall-clock bound of one question, every turn and tool included: once passed, no
 *     further turn is started and the question ends {@code TRUNCATED} with the tools already read (each
 *     provider call is bounded on its own by {@code tms.ai.request-timeout})
 */
@ConfigurationProperties(prefix = "tms.ai.ask")
public record AskTmsProperties(
        @DefaultValue("6") int maxIterations,
        @DefaultValue("80000") long maxTokensPerQuestion,
        @DefaultValue("3000") int maxOutputTokens,
        @DefaultValue("low") String effort,
        @DefaultValue("120s") java.time.Duration maxDuration) {

    public AskTmsProperties {
        maxIterations = Math.max(2, Math.min(maxIterations, 10));
        maxTokensPerQuestion = maxTokensPerQuestion <= 0 ? 80_000 : maxTokensPerQuestion;
        maxOutputTokens = maxOutputTokens <= 0 ? 3000 : maxOutputTokens;
        maxDuration = maxDuration == null || maxDuration.isNegative() || maxDuration.isZero()
                ? java.time.Duration.ofSeconds(120) : maxDuration;
    }

    public static AskTmsProperties defaults() {
        return new AskTmsProperties(6, 80_000, 3000, "low", java.time.Duration.ofSeconds(120));
    }

    public AiEffort turnEffort() {
        return AiEffort.parse(effort, AiEffort.LOW);
    }
}
