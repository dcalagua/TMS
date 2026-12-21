package com.ebim.tms.intelligence.application.settlement;

import com.ebim.tms.intelligence.domain.AiConfidence;
import com.ebim.tms.intelligence.domain.AiNarrationStatus;
import com.ebim.tms.settlement.domain.DiscrepancyType;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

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
@DeclaredNullability
public record DiscrepancyExplanationView(
        UUID discrepancyId,
        UUID invoiceId,
        DiscrepancyType type,
        @Nullable BigDecimal expectedAmount,
        @Nullable BigDecimal invoicedAmount,
        @Nullable BigDecimal differenceAmount,
        String currency,
        DiscrepancyRecommendation baselineRecommendation,
        String baselineReason,
        AiNarrationStatus aiStatus,
        @Nullable String aiModel,
        boolean aiCached,
        @Nullable String summary,
        List<String> likelyCauses,
        @Nullable DiscrepancyRecommendation recommendation,
        @Nullable AiConfidence confidence,
        OffsetDateTime generatedAt) {

    public DiscrepancyExplanationView {
        likelyCauses = likelyCauses == null ? List.of() : List.copyOf(likelyCauses);
    }
}
