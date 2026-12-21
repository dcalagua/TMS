package com.ebim.tms.intelligence.application.settlement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ebim.tms.intelligence.application.AiAssistant;
import com.ebim.tms.intelligence.application.AiBudgetExhaustedException;
import com.ebim.tms.intelligence.domain.AiAvailability;
import com.ebim.tms.intelligence.domain.AiConfidence;
import com.ebim.tms.intelligence.domain.AiFeatures;
import com.ebim.tms.intelligence.domain.AiNarrationStatus;
import com.ebim.tms.intelligence.domain.AiOutcome;
import com.ebim.tms.intelligence.domain.AiRequest;
import com.ebim.tms.intelligence.domain.AiResult;
import com.ebim.tms.settlement.application.DiscrepancyContextQuery;
import com.ebim.tms.settlement.application.DiscrepancyContextView;
import com.ebim.tms.settlement.domain.DiscrepancyType;
import com.ebim.tms.settlement.domain.FreightDiscrepancy;
import com.ebim.tms.shared.security.CompanyScope;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

class DiscrepancyExplainerTest {

    private static final UUID DISCREPANCY = UUID.randomUUID();
    private static final CompanyScope SCOPE = new CompanyScope(UUID.randomUUID(), "C1", "Company", "America/Lima",
            UUID.randomUUID(), "ORG", "Org", Set.of());

    private final DiscrepancyContextQuery query = mock(DiscrepancyContextQuery.class);
    private final AiAssistant assistant = mock(AiAssistant.class);
    private final DiscrepancyExplainer explainer = new DiscrepancyExplainer(query, assistant,
            JsonMapper.builder().build(), Clock.fixed(Instant.parse("2026-12-01T15:00:00Z"), ZoneOffset.UTC));

    private static DiscrepancyContextView context(DiscrepancyType type, String difference,
            FreightDiscrepancy.Status status) {
        return new DiscrepancyContextView(DISCREPANCY, type, status, new BigDecimal("1000.00"),
                difference == null ? null : new BigDecimal("1000.00").add(new BigDecimal(difference)),
                difference == null ? null : new BigDecimal(difference), "Invoiced 1180.00 against expected 1000.00",
                new DiscrepancyContextView.InvoiceFacts(UUID.randomUUID(), "F001-123", "PEN", new BigDecimal("1180.00"),
                        "MATCHED", 1, "PE", "PE", "IGV", null, null, null, null),
                null, null, Map.of("BASE", new BigDecimal("800.00"), "FUEL_SURCHARGE", new BigDecimal("200.00")),
                "PEN", 0);
    }

    @Test
    @DisplayName("baseline: over-billed asks for a credit note, under-billed approves, duplicates are rejected")
    void baseline() {
        assertThat(DiscrepancyBaseline.of(context(DiscrepancyType.LINE_AMOUNT, "180.00",
                FreightDiscrepancy.Status.OPEN))).isEqualTo(
                new DiscrepancyBaseline(DiscrepancyRecommendation.REQUEST_CREDIT_NOTE, "OVERBILLED"));
        assertThat(DiscrepancyBaseline.of(context(DiscrepancyType.TOTAL_AMOUNT, "-20.00",
                FreightDiscrepancy.Status.OPEN)).recommendation()).isEqualTo(DiscrepancyRecommendation.APPROVE);
        assertThat(DiscrepancyBaseline.of(context(DiscrepancyType.DUPLICATE_INVOICE, null,
                FreightDiscrepancy.Status.OPEN)).recommendation()).isEqualTo(DiscrepancyRecommendation.REJECT);
        assertThat(DiscrepancyBaseline.of(context(DiscrepancyType.MISSING_EXPECTED_COST, null,
                FreightDiscrepancy.Status.OPEN)).reason()).isEqualTo("NOT_RATED");
        assertThat(DiscrepancyBaseline.of(context(DiscrepancyType.LINE_AMOUNT, "180.00",
                FreightDiscrepancy.Status.ACCEPTED)).reason()).isEqualTo("ALREADY_RESOLVED");
    }

    @Test
    @DisplayName("AI off: the deterministic baseline and the numbers, and no model call")
    void aiOff() {
        when(query.context(SCOPE, DISCREPANCY)).thenReturn(context(DiscrepancyType.LINE_AMOUNT, "180.00",
                FreightDiscrepancy.Status.OPEN));
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.COMPANY_DISABLED);

        DiscrepancyExplanationView view = explainer.explain(SCOPE, DISCREPANCY);

        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.COMPANY_DISABLED);
        assertThat(view.baselineRecommendation()).isEqualTo(DiscrepancyRecommendation.REQUEST_CREDIT_NOTE);
        assertThat(view.differenceAmount()).isEqualByComparingTo("180.00");
        assertThat(view.summary()).isNull();
        verify(assistant, never()).complete(any(), any());
    }

    @Test
    @DisplayName("AI on: the structured answer is returned beside the baseline")
    void aiOn() {
        when(query.context(SCOPE, DISCREPANCY)).thenReturn(context(DiscrepancyType.LINE_AMOUNT, "180.00",
                FreightDiscrepancy.Status.OPEN));
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.ENABLED);
        when(assistant.complete(eq(SCOPE), any())).thenReturn(AiResult.ok("""
                {"summary":"El transportista facturó 180 por encima de lo esperado.",
                 "likelyCauses":["Recargo de combustible no pactado", "  "],
                 "recommendation":"REQUEST_CREDIT_NOTE","confidence":"MEDIUM"}""", "claude-opus-5-5", 900, 200));

        DiscrepancyExplanationView view = explainer.explain(SCOPE, DISCREPANCY);

        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.GENERATED);
        assertThat(view.recommendation()).isEqualTo(DiscrepancyRecommendation.REQUEST_CREDIT_NOTE);
        assertThat(view.confidence()).isEqualTo(AiConfidence.MEDIUM);
        assertThat(view.likelyCauses()).containsExactly("Recargo de combustible no pactado");
        assertThat(view.aiModel()).isEqualTo("claude-opus-5-5");

        ArgumentCaptor<AiRequest> sent = ArgumentCaptor.forClass(AiRequest.class);
        verify(assistant).complete(eq(SCOPE), sent.capture());
        assertThat(sent.getValue().feature()).isEqualTo(AiFeatures.SETTLEMENT_DISCREPANCY_EXPLANATION);
        assertThat(sent.getValue().responseSchema()).containsKey("required");
        assertThat(sent.getValue().cacheKey()).hasSize(64);
    }

    @Test
    @DisplayName("an answer outside the schema is FAILED, the baseline survives")
    void badAnswer() {
        when(query.context(SCOPE, DISCREPANCY)).thenReturn(context(DiscrepancyType.LINE_AMOUNT, "180.00",
                FreightDiscrepancy.Status.OPEN));
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.ENABLED);
        when(assistant.complete(eq(SCOPE), any())).thenReturn(AiResult.ok("{\"summary\":\"x\",\"recommendation\":\"PAY_DOUBLE\"}",
                "m", 1, 1));

        DiscrepancyExplanationView view = explainer.explain(SCOPE, DISCREPANCY);

        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.FAILED);
        assertThat(view.baselineRecommendation()).isEqualTo(DiscrepancyRecommendation.REQUEST_CREDIT_NOTE);
    }

    @Test
    @DisplayName("a refusal is reported as such")
    void refused() {
        when(query.context(SCOPE, DISCREPANCY)).thenReturn(context(DiscrepancyType.LINE_AMOUNT, "180.00",
                FreightDiscrepancy.Status.OPEN));
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.ENABLED);
        when(assistant.complete(eq(SCOPE), any())).thenReturn(AiResult.notOk(AiOutcome.REFUSED, "m", 5, 0, "refusal"));

        assertThat(explainer.explain(SCOPE, DISCREPANCY).aiStatus()).isEqualTo(AiNarrationStatus.REFUSED);
    }

    @Test
    @DisplayName("a spent budget reaches the caller (429), the explanation was the point")
    void budget() {
        when(query.context(SCOPE, DISCREPANCY)).thenReturn(context(DiscrepancyType.LINE_AMOUNT, "180.00",
                FreightDiscrepancy.Status.OPEN));
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.ENABLED);
        when(assistant.complete(eq(SCOPE), any())).thenThrow(new AiBudgetExhaustedException());

        assertThatThrownBy(() -> explainer.explain(SCOPE, DISCREPANCY)).isInstanceOf(AiBudgetExhaustedException.class);
    }

    @Test
    @DisplayName("the prompt carries numbers, tolerances and rate components - and the baseline")
    void payload() {
        String content = explainer.userContent(context(DiscrepancyType.LINE_AMOUNT, "180.00",
                FreightDiscrepancy.Status.OPEN), new DiscrepancyBaseline(DiscrepancyRecommendation.REQUEST_CREDIT_NOTE,
                "OVERBILLED"));
        assertThat(content).contains("\"difference\":180.00", "FUEL_SURCHARGE", "OVERBILLED", "IGV");
    }
}
