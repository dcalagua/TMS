package com.ebim.tms.intelligence.application;

/**
 * What became of one AI request. Every value except {@link #OK} means "no model text": the feature
 * falls back to its deterministic output and says why.
 */
public enum AiOutcome {
    /** The model answered and the answer is usable. */
    OK,
    /** AI is not in use for this call: switched off for the installation or the company, or unconfigured. */
    DISABLED,
    /** The model declined (stop_reason {@code refusal}), after any server-side fallback. */
    REFUSED,
    /** The answer hit the output ceiling (stop_reason {@code max_tokens}) and is not trusted. */
    TRUNCATED,
    /** The provider failed, timed out, or answered something unusable. */
    FAILED,
    /** The company's daily token budget is spent; resets at 00:00 UTC. */
    BUDGET_EXHAUSTED
}
