package com.ebim.tms.intelligence.application.settlement;

import com.ebim.tms.intelligence.application.AiAssistant;
import com.ebim.tms.intelligence.application.AiAvailability;
import com.ebim.tms.intelligence.application.AiFeatures;
import com.ebim.tms.intelligence.application.AiNarrationStatus;
import com.ebim.tms.intelligence.application.AiRequest;
import com.ebim.tms.intelligence.application.AiResult;
import com.ebim.tms.intelligence.application.ContextHash;
import com.ebim.tms.settlement.application.CarrierInvoiceView;
import com.ebim.tms.settlement.application.DiscrepancyContextQuery;
import com.ebim.tms.settlement.application.DiscrepancyContextView;
import com.ebim.tms.shared.security.CompanyScope;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

/**
 * IA-3: explains why a carrier invoice differs from what TMS expected, and suggests what to do.
 *
 * <p>It <b>recommends and never acts</b>: there is no code path from here to accepting, rejecting or
 * approving anything, and the model has no tools. The person reads the explanation and presses the
 * settlement screen's own buttons, under their own permissions.
 *
 * <p>The deterministic {@link DiscrepancyBaseline} is always returned. With AI off the screen shows
 * that; with AI on, the model's reading sits next to it - and a reader who sees the two disagree
 * has learnt something worth checking.
 *
 * <p>A spent budget is not swallowed here (unlike the briefing): the explanation is what was asked
 * for, so the caller gets {@code 429} and the screen says the budget resets at 00:00 UTC.
 */
@Service
public class DiscrepancyExplainer {

    static final String PROMPT_VERSION = "settlement-discrepancy-v1";

    static final String SYSTEM_PROMPT = """
            You are a freight audit analyst helping the accounts-payable team of a shipper review a \
            carrier invoice inside a TMS. TMS reconciled the invoice against the expected freight cost \
            (from the rate card, or the trip's actual cost when closed) and raised a DISCREPANCY.

            You receive the discrepancy and its facts as JSON: the invoiced line, what TMS expected and \
            on which basis (ACTUAL or ESTIMATED), the tolerance applied, the rate card components of the \
            trip, the tax reading of the received document, and a deterministic baseline recommendation.

            Rules:
            - Write in clear, professional, neutral Latin American Spanish. Use "usted".
            - Use ONLY the facts given. Do not invent tariffs, surcharges, agreements, documents or \
            events. When a cause is a hypothesis, say what would confirm it.
            - Compare the numbers: which component or charge explains the difference, whether the \
            expected figure is only an estimate, whether taxes or withholdings could explain it, \
            whether it is within the tolerance.
            - "difference" is invoiced minus expected: positive means the carrier billed MORE than expected.
            - recommendation: APPROVE (accept; the difference favours the shipper or is justified), \
            REJECT (duplicate, wrong currency, or unjustified as presented), REQUEST_CREDIT_NOTE \
            (over-billed: ask the carrier for a credit note for the excess), INVESTIGATE (the facts do \
            not decide it). You may disagree with the baseline when the facts justify it.
            - confidence: HIGH only when the numbers alone explain the difference; LOW when key facts \
            are missing (no expected cost, estimate only, unrated trip).
            - You recommend; a person decides. Never say the discrepancy was resolved.
            - summary: 2 to 3 sentences. likelyCauses: 1 to 4 short items, most likely first.""";

    static final Map<String, Object> SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of(
                    "summary", Map.of("type", "string"),
                    "likelyCauses", Map.of("type", "array", "items", Map.of("type", "string")),
                    "recommendation", Map.of("type", "string",
                            "enum", Arrays.stream(DiscrepancyRecommendation.values()).map(Enum::name).toList()),
                    "confidence", Map.of("type", "string", "enum", List.of("LOW", "MEDIUM", "HIGH"))),
            "required", List.of("summary", "likelyCauses", "recommendation", "confidence"),
            "additionalProperties", false);

    private final DiscrepancyContextQuery contextQuery;
    private final AiAssistant assistant;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public DiscrepancyExplainer(DiscrepancyContextQuery contextQuery, AiAssistant assistant,
            ObjectMapper objectMapper, Clock clock) {
        this.contextQuery = contextQuery;
        this.assistant = assistant;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public DiscrepancyExplanationView explain(CompanyScope scope, UUID discrepancyId) {
        DiscrepancyContextView context = contextQuery.context(scope, discrepancyId);
        DiscrepancyBaseline baseline = DiscrepancyBaseline.of(context);

        AiAvailability availability = assistant.availability(scope);
        if (availability != AiAvailability.ENABLED) {
            return view(context, baseline, AiNarrationStatus.of(availability), null, null);
        }
        AiRequest request = AiRequest.structured(AiFeatures.SETTLEMENT_DISCREPANCY_EXPLANATION, SYSTEM_PROMPT,
                userContent(context, baseline), SCHEMA, situation(context));
        // AiBudgetExhaustedException propagates: 429 to the caller, by design.
        AiResult result = assistant.complete(scope, request);
        if (!result.isOk()) {
            return view(context, baseline, AiNarrationStatus.of(result), null, null);
        }
        Optional<Explanation> explanation = read(result.text());
        if (explanation.isEmpty()) {
            return view(context, baseline, AiNarrationStatus.FAILED, null, null);
        }
        return view(context, baseline, AiNarrationStatus.GENERATED, result, explanation.get());
    }

    String userContent(DiscrepancyContextView context, DiscrepancyBaseline baseline) {
        Map<String, Object> payload = new LinkedHashMap<>();
        Map<String, Object> discrepancy = new LinkedHashMap<>();
        discrepancy.put("type", context.type().name());
        discrepancy.put("status", context.status().name());
        discrepancy.put("expected", context.expectedAmount());
        discrepancy.put("invoiced", context.invoicedAmount());
        discrepancy.put("difference", context.differenceAmount());
        discrepancy.put("reconciliationNote", context.detail());
        payload.put("discrepancy", discrepancy);

        DiscrepancyContextView.InvoiceFacts invoice = context.invoice();
        Map<String, Object> header = new LinkedHashMap<>();
        header.put("currency", invoice.currency());
        header.put("total", invoice.totalAmount());
        header.put("status", invoice.status());
        header.put("lineCount", invoice.lineCount());
        header.put("fiscalCountry", invoice.fiscalCountry());
        header.put("taxRegime", invoice.regime());
        header.put("vatLabel", invoice.vatLabel());
        header.put("subtotal", invoice.subtotalAmount());
        header.put("taxRate", invoice.taxRate());
        header.put("taxAmount", invoice.taxAmount());
        header.put("withholdingTotal", invoice.withholdingTotalAmount());
        header.put("otherOpenDiscrepancies", context.otherOpenDiscrepancies());
        payload.put("invoice", header);

        CarrierInvoiceView.LineView line = context.line();
        if (line != null) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("lineNumber", line.lineNumber());
            row.put("shipment", line.shipmentNumber());
            row.put("chargeCode", line.chargeCode() == null ? null : line.chargeCode().name());
            row.put("description", line.description());
            row.put("quantity", line.quantity());
            row.put("unitAmount", line.unitAmount());
            row.put("lineAmount", line.lineAmount());
            row.put("expectedAmount", line.expectedAmount());
            row.put("expectedBasis", line.expectedBasis() == null ? null : line.expectedBasis().name());
            row.put("tripActualCost", line.actualAmount());
            row.put("difference", line.differenceAmount());
            row.put("penaltyReason", line.penaltyReason());
            payload.put("invoiceLine", row);
        }

        CarrierInvoiceView.MatchView match = context.match();
        if (match != null) {
            Map<String, Object> reconciliation = new LinkedHashMap<>();
            reconciliation.put("status", match.status() == null ? null : match.status().name());
            reconciliation.put("expected", match.expectedAmount());
            reconciliation.put("tripActualCost", match.actualAmount());
            reconciliation.put("invoiced", match.invoicedAmount());
            reconciliation.put("difference", match.differenceAmount());
            reconciliation.put("expectedBasis", match.expectedBasis() == null ? null : match.expectedBasis().name());
            reconciliation.put("toleranceAbsolute", match.toleranceAbsolute());
            reconciliation.put("tolerancePercentage", match.tolerancePercentage());
            reconciliation.put("matchedTrips", match.matchedTripCount());
            reconciliation.put("unmatchedLines", match.unmatchedLineCount());
            payload.put("reconciliation", reconciliation);
        }
        if (!context.rateComponents().isEmpty()) {
            payload.put("rateCardComponents", Map.of("currency", String.valueOf(context.rateCurrency()),
                    "estimatedByComponent", context.rateComponents()));
        }
        payload.put("baseline", Map.of("recommendation", baseline.recommendation().name(),
                "reason", baseline.reason()));
        return "Discrepancy to explain (JSON):\n" + objectMapper.writeValueAsString(payload);
    }

    /** Same discrepancy in the same state: same words. A resolved or re-matched one is a new situation. */
    static String situation(DiscrepancyContextView context) {
        return ContextHash.of(PROMPT_VERSION + '|' + context.discrepancyId() + '|' + context.status() + '|'
                + context.expectedAmount() + '|' + context.invoicedAmount() + '|' + context.differenceAmount()
                + '|' + (context.match() == null ? "-" : context.match().computedAt()));
    }

    Optional<Explanation> read(String text) {
        Explanation explanation;
        try {
            explanation = objectMapper.readValue(text, Explanation.class);
        } catch (RuntimeException unreadable) {
            return Optional.empty();
        }
        if (explanation == null || explanation.summary() == null || explanation.summary().isBlank()
                || explanation.recommendation() == null) {
            return Optional.empty();
        }
        String confidence = explanation.confidence() == null ? "LOW" : explanation.confidence();
        if (!List.of("LOW", "MEDIUM", "HIGH").contains(confidence)) {
            confidence = "LOW";
        }
        List<String> causes = explanation.likelyCauses() == null ? List.of()
                : explanation.likelyCauses().stream().filter(cause -> cause != null && !cause.isBlank())
                        .map(String::strip).limit(6).toList();
        return Optional.of(new Explanation(explanation.summary().strip(), causes, explanation.recommendation(),
                confidence));
    }

    private DiscrepancyExplanationView view(DiscrepancyContextView context, DiscrepancyBaseline baseline,
            AiNarrationStatus status, AiResult result, Explanation explanation) {
        return new DiscrepancyExplanationView(context.discrepancyId(), context.invoice().invoiceId(), context.type(),
                context.expectedAmount(), context.invoicedAmount(), context.differenceAmount(),
                context.invoice().currency(), baseline.recommendation(), baseline.reason(), status,
                result == null ? null : result.model(), result != null && result.cached(),
                explanation == null ? null : explanation.summary(),
                explanation == null ? List.of() : explanation.likelyCauses(),
                explanation == null ? null : explanation.recommendation(),
                explanation == null ? null : explanation.confidence(),
                OffsetDateTime.now(clock));
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Explanation(String summary, List<String> likelyCauses, DiscrepancyRecommendation recommendation,
            String confidence) {
    }
}
