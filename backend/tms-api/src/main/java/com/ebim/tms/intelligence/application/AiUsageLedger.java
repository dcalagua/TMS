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
     */
    record Entry(UUID companyId, String feature, String model, long inputTokens, long outputTokens,
            AiOutcome outcome, UUID appUserId, Integer durationMs) {
    }
}
