package com.ebim.tms.intelligence.application.port;

import com.ebim.tms.intelligence.domain.AiOutcome;
import java.time.Instant;
import java.util.UUID;

/**
 * {@code tms.ai_usage} (V77): one row per model call, with the tokens the provider reported. The
 * daily budget is read back from it, so the ceiling survives restarts and is shared by replicas.
 * Never holds prompt or response text.
 */
public interface AiUsageLedger {

    /**
     * Input + output tokens this company spent since {@code since} - every caller's, carriers' included,
     * even when the caller is carrier-scoped and RLS (V83) would show it only its own rows (security
     * review 2026-11-30, NS-06).
     */
    long tokensSince(UUID companyId, Instant since);

    /**
     * Input + output tokens one carrier's portal users spent since {@code since}, for the carrier's own
     * share of the budget. The default - the company's total - is the conservative answer for an
     * implementation that cannot tell carriers apart.
     */
    default long carrierTokensSince(UUID companyId, UUID carrierId, Instant since) {
        return tokensSince(companyId, since);
    }

    void record(Entry entry);

    /**
     * @param appUserId who asked; {@code null} for a machine caller
     * @param durationMs wall time of the provider call; {@code null} when none was made
     * @param carrierId the carrier a carrier-portal caller acts for (V83, IA-6); {@code null} for every
     *     office caller. A carrier transaction writes and reads only its own carrier's rows (RLS); the
     *     budget check reads the company's total apart from that, and the carrier's own share from this.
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
