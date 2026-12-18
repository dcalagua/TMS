package com.ebim.tms.intelligence.application.port;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/**
 * Read-only aggregates over {@code tms.ai_usage} (V77) for the AI hub: who used which feature, how
 * often, and what it cost in tokens. The ledger holds no prompt and no answer, so neither does
 * anything here. Separate from {@code AiUsageLedger}, which is the metering write path and the
 * budget gate.
 */
public interface AiUsageStatistics {

    /**
     * Per feature since {@code since}.
     *
     * @param calls every row (including refusals for budget)
     * @param okCalls rows whose outcome is {@code OK}
     * @param lastUsedAt the newest row, whatever its outcome
     */
    record FeatureUsage(String feature, long calls, long okCalls, long inputTokens, long outputTokens,
            Instant lastUsedAt) {

        public long tokens() {
            return inputTokens + outputTokens;
        }
    }

    /** One feature on one day of the company's calendar. */
    record DailyUsage(LocalDate day, String feature, long calls, long okCalls, long tokens) {
    }

    List<FeatureUsage> byFeatureSince(UUID companyId, Instant since);

    /** The newest call of every feature the company ever used (the "last used" of each capability card). */
    List<FeatureUsage> lastUse(UUID companyId);

    /** {@code from} and {@code to} are both inclusive days in {@code zone}. */
    List<DailyUsage> byDay(UUID companyId, LocalDate from, LocalDate to, ZoneId zone);
}
