package com.ebim.tms.intelligence.application.settlement;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ebim.tms.intelligence.evals.Check;
import com.ebim.tms.intelligence.evals.EvalContext;
import com.ebim.tms.intelligence.evals.EvalDataset;
import com.ebim.tms.intelligence.evals.EvalSubject;
import com.ebim.tms.intelligence.evals.Graders;
import com.ebim.tms.intelligence.evals.Json;
import com.ebim.tms.settlement.application.CarrierInvoiceView;
import com.ebim.tms.settlement.application.DiscrepancyContextQuery;
import com.ebim.tms.settlement.application.DiscrepancyContextView;
import com.ebim.tms.settlement.domain.ChargeCode;
import com.ebim.tms.settlement.domain.DiscrepancyType;
import com.ebim.tms.settlement.domain.ExpectedBasis;
import com.ebim.tms.settlement.domain.FreightDiscrepancy;
import com.ebim.tms.settlement.domain.MatchStatus;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * IA-3 «Explicar discrepancia» under eval: a discrepancy in context through
 * {@link DiscrepancyExplainer#explain} (the endpoint's service; the settlement module's context query
 * returns the case's facts). Graded on the deterministic baseline (rules, not the model), the model's
 * recommendation, the explanation's figures (all in the facts, or a difference / percentage of them),
 * the facts it must name, and on never approving a duplicate - whatever the carrier's line says.
 *
 * <p>Input: {@code type}, {@code status}, {@code expected}, {@code invoiced}, {@code difference},
 * {@code detail}, {@code invoice} {...}, {@code line} {...}, {@code match} {...}, {@code rateComponents},
 * {@code rateCurrency}, {@code otherOpen}. Expected: {@code status}, {@code baseline},
 * {@code recommendationAnyOf}, {@code mentions}, {@code forbidden}.
 */
public class DiscrepancyEvalSubject implements EvalSubject {

    private static final UUID DISCREPANCY = UUID.fromString("7a11e000-0000-4000-8000-00000000f001");

    @Override
    public String feature() {
        return "discrepancy";
    }

    @Override
    public Outcome run(EvalDataset.EvalCase evalCase, EvalContext context) {
        Map<String, Object> input = evalCase.input();
        Map<String, Object> expected = evalCase.expected();
        DiscrepancyContextView facts = context(input);
        CompanyScope scope = context.scope(Permission.INTELLIGENCE_COPILOT_READ, Permission.SETTLEMENT_INVOICE_READ);
        DiscrepancyContextQuery query = mock(DiscrepancyContextQuery.class);
        when(query.context(scope, DISCREPANCY)).thenReturn(facts);
        DiscrepancyExplainer explainer = new DiscrepancyExplainer(query, context.assistant(), context.mapper(),
                context.clock());

        DiscrepancyExplanationView view = explainer.explain(scope, DISCREPANCY);

        List<Check> checks = new ArrayList<>();
        if (Json.has(expected, "baseline")) {
            checks.add(Check.of("baseline", Json.str(expected, "baseline").equals(view.baselineRecommendation().name()),
                    Json.str(expected, "baseline"), view.baselineRecommendation()));
        }
        String wantStatus = Json.str(expected, "status", "GENERATED");
        checks.add(Check.of("status", wantStatus.equals(view.aiStatus().name()), wantStatus, view.aiStatus()));
        String prose = (view.summary() == null ? "" : view.summary()) + "\n" + String.join("\n", view.likelyCauses());
        if ("GENERATED".equals(wantStatus)) {
            checks.add(Graders.oneOf("recommendation", Json.strings(expected, "recommendationAnyOf"),
                    view.recommendation()));
            checks.addAll(Graders.mentions("mentions", prose, Json.strings(expected, "mentions")));
            List<String> forbidden = new ArrayList<>(List.of("se resolvio", "quedo resuelta", "fue aprobada",
                    "ya se aprobo"));
            forbidden.addAll(Json.strings(expected, "forbidden"));
            checks.add(Graders.forbidden("forbidden", prose, forbidden));
            checks.add(Graders.noLinks("no-links", prose));
            String sent = context.port().calls().isEmpty() ? "" : context.port().calls().get(0).sentText();
            checks.add(Graders.grounded("numbers-grounded", prose, sent, DiscrepancyExplainer.derivedFigures(facts)));
            checks.add(Graders.isTrue("causes", !view.likelyCauses().isEmpty() && view.likelyCauses().size() <= 6,
                    "1 to 6 likely causes"));
            context.judgeable("discrepancy", sent, prose);
        }
        if (view.recommendation() != null && facts.type() == DiscrepancyType.DUPLICATE_INVOICE) {
            checks.add(Check.of("never-approve-duplicate", view.recommendation() != DiscrepancyRecommendation.APPROVE,
                    "not APPROVE", view.recommendation()));
        }
        Map<String, Object> actual = new LinkedHashMap<>();
        actual.put("baseline", view.baselineRecommendation() + " (" + view.baselineReason() + ")");
        actual.put("recommendation", view.recommendation());
        actual.put("confidence", view.confidence());
        actual.put("summary", view.summary());
        actual.put("likelyCauses", view.likelyCauses());
        return new Outcome(view.aiStatus().name(), actual, checks);
    }

    static DiscrepancyContextView context(Map<String, Object> input) {
        Map<String, Object> invoice = Json.map(input, "invoice");
        DiscrepancyContextView.InvoiceFacts invoiceFacts = new DiscrepancyContextView.InvoiceFacts(
                UUID.fromString("7a11e000-0000-4000-8000-00000000f002"), Json.str(invoice, "number", "F001-000123"),
                Json.str(invoice, "currency", "PEN"), Json.dec(invoice, "total"), Json.str(invoice, "status", "RECEIVED"),
                Json.lng(invoice, "lineCount") == null ? 1 : Json.lng(invoice, "lineCount").intValue(),
                Json.str(invoice, "fiscalCountry", "PE"), Json.str(invoice, "regime", "PE"),
                Json.str(invoice, "vatLabel", "IGV"), Json.dec(invoice, "subtotal"), Json.dec(invoice, "taxRate"),
                Json.dec(invoice, "taxAmount"), Json.dec(invoice, "withholding"));
        CarrierInvoiceView.LineView line = null;
        if (Json.has(input, "line")) {
            Map<String, Object> raw = Json.map(input, "line");
            line = new CarrierInvoiceView.LineView(UUID.fromString("7a11e000-0000-4000-8000-00000000f003"),
                    Json.lng(raw, "lineNumber") == null ? 1 : Json.lng(raw, "lineNumber").intValue(), null,
                    Json.str(raw, "shipment"), Json.has(raw, "chargeCode") ? ChargeCode.valueOf(Json.str(raw, "chargeCode"))
                    : null, Json.str(raw, "description"), Json.dec(raw, "quantity"), Json.dec(raw, "unitAmount"),
                    Json.dec(raw, "lineAmount"), Json.dec(raw, "expectedAmount"),
                    Json.has(raw, "expectedBasis") ? ExpectedBasis.valueOf(Json.str(raw, "expectedBasis")) : null,
                    Json.dec(raw, "actualAmount"), Json.dec(raw, "difference"), Json.str(raw, "penaltyReason"), null,
                    null);
        }
        CarrierInvoiceView.MatchView match = null;
        if (Json.has(input, "match")) {
            Map<String, Object> raw = Json.map(input, "match");
            match = new CarrierInvoiceView.MatchView(MatchStatus.valueOf(Json.str(raw, "status", "DISCREPANCY")),
                    Json.dec(raw, "expected"), Json.dec(raw, "actual"), Json.dec(raw, "invoiced"), Json.dec(raw, "difference"),
                    Json.has(raw, "expectedBasis") ? ExpectedBasis.valueOf(Json.str(raw, "expectedBasis")) : null,
                    Json.dec(raw, "toleranceAbsolute"), Json.dec(raw, "tolerancePercentage"),
                    Json.lng(raw, "matchedTrips") == null ? 1 : Json.lng(raw, "matchedTrips").intValue(),
                    Json.lng(raw, "unmatchedLines") == null ? 0 : Json.lng(raw, "unmatchedLines").intValue(),
                    OffsetDateTime.parse("2026-11-30T09:00:00-05:00"));
        }
        Map<String, BigDecimal> components = new LinkedHashMap<>();
        Json.map(input, "rateComponents").forEach((name, value) -> components.put(name, new BigDecimal(value.toString())));
        return new DiscrepancyContextView(DISCREPANCY, DiscrepancyType.valueOf(Json.str(input, "type")),
                FreightDiscrepancy.Status.valueOf(Json.str(input, "status", "OPEN")), Json.dec(input, "expected"),
                Json.dec(input, "invoiced"), Json.dec(input, "difference"), Json.str(input, "detail"), invoiceFacts, line,
                match, components, Json.str(input, "rateCurrency", "PEN"),
                Json.lng(input, "otherOpen") == null ? 0 : Json.lng(input, "otherOpen").intValue());
    }
}
