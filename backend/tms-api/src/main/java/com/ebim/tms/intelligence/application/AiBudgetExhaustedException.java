package com.ebim.tms.intelligence.application;

import com.ebim.tms.shared.api.ProblemType;
import com.ebim.tms.shared.api.ProblemTypedException;

/**
 * The company spent its daily AI token budget ({@code tms.ai.daily-token-budget}). Answered as
 * {@code 429 rate-limited}: nothing is broken and the budget resets at 00:00 UTC.
 *
 * <p>A feature that has a deterministic answer (the copilot briefing) catches this and returns its
 * findings with the status {@code BUDGET_EXHAUSTED}; one whose value is the model's answer lets it
 * reach the caller.
 */
public class AiBudgetExhaustedException extends ProblemTypedException {

    private static final long serialVersionUID = 1L;

    public AiBudgetExhaustedException() {
        super(ProblemType.RATE_LIMITED,
                "The company's daily AI budget is spent. It resets at 00:00 UTC; the deterministic findings "
                        + "remain available.");
    }
}
