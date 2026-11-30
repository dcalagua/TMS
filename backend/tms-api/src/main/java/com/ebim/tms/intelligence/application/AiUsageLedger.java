package com.ebim.tms.intelligence.application;

import java.time.Instant;
import java.util.UUID;

/**
 * {@code tms.ai_usage} (V77): one row per model call, with the tokens the provider reported. The
 * daily budget is read back from it, so the ceiling survives restarts and is shared by replicas.
 * Never holds prompt or response text.
 */
public interface AiUsageLedger {

    /** Input + output tokens this company spent since {@code since}. */
    long tokensSince(UUID companyId, Instant since);

    void record(Entry entry);

    /**
     * @param appUserId who asked; {@code null} for a machine caller
     * @param durationMs wall time of the provider call; {@code null} when none was made
     * @param carrierId the carrier a carrier-portal caller acts for (V83, IA-6); {@code null} for every
     *     office caller. A carrier transaction writes and reads only its own carrier's rows (RLS), so
     *     for a carrier the budget check counts that carrier's spend against the company ceiling.
     */
    record Entry(UUID companyId, String feature, String model, long inputTokens, long outputTokens,
            AiOutcome outcome, UUID appUserId, Integer durationMs, UUID carrierId) {

        /** An office caller's entry - every feature before IA-6. */
        public Entry(UUID companyId, String feature, String model, long inputTokens, long outputTokens,
                AiOutcome outcome, UUID appUserId, Integer durationMs) {
            this(companyId, feature, model, inputTokens, outputTokens, outcome, appUserId, durationMs, null);
        }
    }
}
