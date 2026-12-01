package com.ebim.tms.intelligence.evals;

import java.util.Locale;

/**
 * How the AI eval suite gets its model answers (docs/ai/EVALS.md).
 *
 * <ul>
 *   <li>{@link #MOCK} - the answers recorded in each case ({@code mock}) are replayed through the real
 *       feature code: prompt building, the {@code AiAssistant} gates, parsing, validation, the
 *       deterministic halves and the graders. Offline, free, deterministic. Tests the pipeline and the
 *       graders, not the model.</li>
 *   <li>{@link #LIVE} - the same cases against the real Anthropic API through the production adapter.
 *       Costs money; refused unless {@code tms.ai.evals.live-confirmed=true} (set by
 *       {@code scripts/ai-evals/run.sh --live} after it printed the cost estimate) and a key is in the
 *       environment. Never in CI unless {@code tms.ai.evals.allow-ci=true}.</li>
 * </ul>
 */
public enum EvalMode {
    MOCK,
    LIVE;

    public static EvalMode fromSystemProperties() {
        String raw = System.getProperty("tms.ai.evals.mode", "mock");
        return "live".equals(raw.strip().toLowerCase(Locale.ROOT)) ? LIVE : MOCK;
    }

    public String dir() {
        return name().toLowerCase(Locale.ROOT);
    }
}
