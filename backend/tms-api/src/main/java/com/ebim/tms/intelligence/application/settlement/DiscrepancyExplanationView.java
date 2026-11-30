package com.ebim.tms.intelligence.application.settlement;

import com.ebim.tms.intelligence.application.AiNarrationStatus;
import com.ebim.tms.settlement.domain.DiscrepancyType;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * IA-3's answer: why an invoice differs, and what a person might do about it. A recommendation, never
 * a decision - nothing on this view changes the discrepancy.
 *
 * @param baselineRecommendation the deterministic suggestion, always present
 * @param baselineReason its reason code
 * @param aiStatus whether the fields below came from the model, and if not why
 * @param summary the model's explanation in Spanish, or {@code null}
 * @param likelyCauses the model's likely causes, most likely first; empty without AI
 * @param recommendation the model's suggestion, or {@code null} without AI
 * @param confidence LOW, MEDIUM or HIGH, or {@code null} without AI
 */
public record DiscrepancyExplanationView(
        UUID discrepancyId,
        UUID invoiceId,
        DiscrepancyType type,
        BigDecimal expectedAmount,
        BigDecimal invoicedAmount,
        BigDecimal differenceAmount,
        String currency,
        DiscrepancyRecommendation baselineRecommendation,
        String baselineReason,
        AiNarrationStatus aiStatus,
        String aiModel,
        boolean aiCached,
        String summary,
        List<String> likelyCauses,
        DiscrepancyRecommendation recommendation,
        String confidence,
        OffsetDateTime generatedAt) {

    public DiscrepancyExplanationView {
        likelyCauses = likelyCauses == null ? List.of() : List.copyOf(likelyCauses);
    }
}
