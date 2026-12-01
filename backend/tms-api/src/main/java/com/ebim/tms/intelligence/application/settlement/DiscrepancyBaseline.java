package com.ebim.tms.intelligence.application.settlement;

import com.ebim.tms.settlement.application.DiscrepancyContextView;
import com.ebim.tms.settlement.domain.FreightDiscrepancy;
import java.math.BigDecimal;

/**
 * The deterministic reading of a discrepancy - what the explainer says with AI switched off, and the
 * anchor the model is shown. Pure: same discrepancy, same answer.
 *
 * @param reason a code the screen words: OVERBILLED, UNDERBILLED, DUPLICATE, CURRENCY_MISMATCH,
 *     NO_TRIP_MATCH, NOT_RATED, PENALTY_REVIEW, NO_DIFFERENCE, ALREADY_RESOLVED
 */
public record DiscrepancyBaseline(DiscrepancyRecommendation recommendation, String reason) {

    public static DiscrepancyBaseline of(DiscrepancyContextView context) {
        if (context.status() != FreightDiscrepancy.Status.OPEN) {
            return new DiscrepancyBaseline(DiscrepancyRecommendation.INVESTIGATE, "ALREADY_RESOLVED");
        }
        return switch (context.type()) {
            case DUPLICATE_INVOICE -> new DiscrepancyBaseline(DiscrepancyRecommendation.REJECT, "DUPLICATE");
            case CURRENCY_MISMATCH -> new DiscrepancyBaseline(DiscrepancyRecommendation.REJECT, "CURRENCY_MISMATCH");
            case UNMATCHED_TRIP -> new DiscrepancyBaseline(DiscrepancyRecommendation.INVESTIGATE, "NO_TRIP_MATCH");
            case MISSING_EXPECTED_COST -> new DiscrepancyBaseline(DiscrepancyRecommendation.INVESTIGATE, "NOT_RATED");
            case PENALTY -> new DiscrepancyBaseline(DiscrepancyRecommendation.INVESTIGATE, "PENALTY_REVIEW");
            case TOTAL_AMOUNT, LINE_AMOUNT -> byDifference(context.differenceAmount());
        };
    }

    /** Difference = invoiced - expected (FreightMatcher): positive is billed above what TMS expected. */
    private static DiscrepancyBaseline byDifference(BigDecimal difference) {
        if (difference == null || difference.signum() == 0) {
            return new DiscrepancyBaseline(DiscrepancyRecommendation.INVESTIGATE, "NO_DIFFERENCE");
        }
        return difference.signum() > 0
                ? new DiscrepancyBaseline(DiscrepancyRecommendation.REQUEST_CREDIT_NOTE, "OVERBILLED")
                : new DiscrepancyBaseline(DiscrepancyRecommendation.APPROVE, "UNDERBILLED");
    }
}
