package com.ebim.tms.intelligence.application.intake;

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
import com.ebim.tms.intelligence.application.intake.OrderDraftView.Issue;
import com.ebim.tms.intelligence.domain.AiAvailability;
import com.ebim.tms.intelligence.domain.AiConfidence;
import com.ebim.tms.intelligence.domain.AiContent;
import com.ebim.tms.intelligence.domain.AiFeatures;
import com.ebim.tms.intelligence.domain.AiNarrationStatus;
import com.ebim.tms.intelligence.domain.AiOutcome;
import com.ebim.tms.intelligence.domain.AiRequest;
import com.ebim.tms.intelligence.domain.AiResult;
import com.ebim.tms.orders.domain.OrderPriority;
import com.ebim.tms.shared.security.CompanyScope;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

/**
 * IA-4 without Spring, a database or a model: a mocked {@link AiAssistant} answers in the schema,
 * the masters are in memory. What is under test is the deterministic half - parsing, master
 * resolution, validation - and what is (not) sent to the model.
 */
class OrderIntakeAssistantTest {

    private static final CompanyScope SCOPE = new CompanyScope(UUID.randomUUID(), "C1", "Company", "America/Lima",
            UUID.randomUUID(), "O1", "Org", Set.of());
    /** 2026-11-30 10:00 in Lima. */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-30T15:00:00Z"), ZoneOffset.UTC);

    private final AiAssistant assistant = mock(AiAssistant.class);
    private final CompanyIntakeMasters companyMasters = mock(CompanyIntakeMasters.class);
    private final InMemoryIntakeMasters masters = new InMemoryIntakeMasters()
            .origin("CD-LIMA", "CD Lima")
            .destination("T-045", "TOTTUS MEGAPLAZA")
            .destination("PV-012", "Plaza Vea Megaplaza")
            .material("SKU-100", "Cemento Sol 42.5 kg");
    private final OrderIntakeAssistant intake =
            new OrderIntakeAssistant(assistant, companyMasters, JsonMapper.builder().build(), CLOCK);

    private static final String EMAIL = """
            Hola, por favor programar para mañana:
            - Tottus Megaplaza (T-045): 120 cajas de cemento SKU-100, de 8 a 12. OC 4500123
            - Plaza Vea Megaplaza: 30 bolsas de pintura blanca
            Gracias, Rosa""";

    private static final String MODEL_ANSWER = """
            {"orders":[
              {"originCode":"","originName":"","destinationCode":"T-045","destinationName":"Tottus Megaplaza",
               "customerName":"Tottus","customerReference":"4500123","serviceDate":"2026-12-01","priority":"NORMAL",
               "windowStart":"08:00","windowEnd":"12:00","declaredWeightKg":"","declaredPallets":"",
               "lines":[{"materialCode":"SKU-100","materialDescription":"cemento","quantity":"120","uom":"cajas",
                         "confidence":"HIGH"}],
               "sourceExcerpt":"Tottus Megaplaza (T-045): 120 cajas de cemento SKU-100, de 8 a 12. OC 4500123",
               "confidence":{"origin":"LOW","destination":"HIGH","customer":"MEDIUM","serviceDate":"MEDIUM",
                             "window":"HIGH","lines":"HIGH"}},
              {"originCode":"","originName":"","destinationCode":"","destinationName":"Plaza Vea Megaplasa",
               "customerName":"","customerReference":"","serviceDate":"2026-12-01","priority":"URGENT",
               "windowStart":"","windowEnd":"","declaredWeightKg":"","declaredPallets":"",
               "lines":[{"materialCode":"","materialDescription":"pintura blanca","quantity":"treinta","uom":"",
                         "confidence":"LOW"}],
               "sourceExcerpt":"Plaza Vea Megaplaza: 30 bolsas de pintura blanca",
               "confidence":{"origin":"LOW","destination":"HIGH","customer":"LOW","serviceDate":"MEDIUM",
                             "window":"LOW","lines":"LOW"}}
            ],"warnings":["La segunda línea no tiene código de material."]}""";

    private void enabled() {
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.ENABLED);
        when(companyMasters.forScope(SCOPE)).thenReturn(masters);
    }

    @Test
    @DisplayName("the model reads, Java resolves and validates: a ready draft and one with flagged fields")
    void draftsFromAnEmail() {
        enabled();
        when(assistant.complete(eq(SCOPE), any())).thenReturn(AiResult.ok(MODEL_ANSWER, "scripted", 900, 400));

        OrderIntakeView view = intake.read(SCOPE, new OrderIntakeRequest(EMAIL, OrderIntakeSource.EMAIL, null));

        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.GENERATED);
        assertThat(view.drafts()).hasSize(2);
        assertThat(view.readyCount()).isEqualTo(1);
        assertThat(view.warnings()).containsExactly("La segunda línea no tiene código de material.");

        OrderDraftView first = view.drafts().get(0);
        assertThat(first.ready()).isTrue();
        assertThat(first.origin().matchedBy()).isEqualTo(MasterMatch.MatchedBy.ONLY_ONE);
        assertThat(first.origin().code()).isEqualTo("CD-LIMA");
        assertThat(first.destination().matchedBy()).isEqualTo(MasterMatch.MatchedBy.CODE);
        assertThat(first.destination().code()).isEqualTo("T-045");
        assertThat(first.serviceDate()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(first.windowStart()).isEqualTo(LocalTime.of(8, 0));
        assertThat(first.customerReference()).isEqualTo("4500123");
        assertThat(first.lines()).singleElement().satisfies(line -> {
            assertThat(line.materialCode()).isEqualTo("SKU-100");
            assertThat(line.material().status()).isEqualTo(MasterMatch.Status.RESOLVED);
            assertThat(line.quantity()).isEqualByComparingTo("120");
            assertThat(line.uom()).isEqualTo("CJ");
        });
        assertThat(first.confidence()).containsEntry("destination", AiConfidence.HIGH)
                .containsEntry("serviceDate", AiConfidence.MEDIUM);

        OrderDraftView second = view.drafts().get(1);
        assertThat(second.ready()).isFalse();
        assertThat(second.priority()).isEqualTo(OrderPriority.URGENT);
        // The typo still finds the store by name.
        assertThat(second.destination().code()).isEqualTo("PV-012");
        assertThat(second.issues()).extracting(Issue::code)
                .contains("MATERIAL_CODE_MISSING", "AMOUNT_INVALID", "UOM_MISSING");
    }

    @Test
    @DisplayName("only the text, today's date and the catalogue are sent - never a master")
    void whatIsSent() {
        enabled();
        when(assistant.complete(eq(SCOPE), any())).thenReturn(AiResult.ok("{\"orders\":[],\"warnings\":[]}", "m", 1, 1));

        intake.read(SCOPE, new OrderIntakeRequest(EMAIL, null, "pedido.eml"));

        ArgumentCaptor<AiRequest> sent = ArgumentCaptor.forClass(AiRequest.class);
        verify(assistant).complete(eq(SCOPE), sent.capture());
        AiRequest request = sent.getValue();
        assertThat(request.feature()).isEqualTo(AiFeatures.ORDER_INTAKE);
        assertThat(request.responseSchema()).isEqualTo(Extraction.SCHEMA);
        String user = ((AiContent.Text) request.content().get(0)).text();
        assertThat(user).contains("\"today\":\"2026-11-30\"", "Tottus Megaplaza", "pedido.eml", "URGENT");
        // No master reaches the model: not the origin, not the other store's code.
        assertThat(user).doesNotContain("CD-LIMA", "PV-012", "Cemento Sol");
    }

    @Test
    @DisplayName("AI off for the company: no call, no drafts, the status says why")
    void disabled() {
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.COMPANY_DISABLED);

        OrderIntakeView view = intake.read(SCOPE, new OrderIntakeRequest(EMAIL, OrderIntakeSource.EMAIL, null));

        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.COMPANY_DISABLED);
        assertThat(view.drafts()).isEmpty();
        verify(assistant, never()).complete(any(), any());
    }

    @Test
    @DisplayName("an answer outside the schema is FAILED, a refusal REFUSED, a spent budget propagates (429)")
    void failures() {
        enabled();
        when(assistant.complete(eq(SCOPE), any())).thenReturn(AiResult.ok("not json", "m", 1, 1));
        assertThat(intake.read(SCOPE, new OrderIntakeRequest(EMAIL, null, null)).aiStatus())
                .isEqualTo(AiNarrationStatus.FAILED);

        when(assistant.complete(eq(SCOPE), any())).thenReturn(AiResult.notOk(AiOutcome.REFUSED, "m", 1, 0, "refusal"));
        assertThat(intake.read(SCOPE, new OrderIntakeRequest(EMAIL, null, null)).aiStatus())
                .isEqualTo(AiNarrationStatus.REFUSED);

        when(assistant.complete(eq(SCOPE), any())).thenThrow(new AiBudgetExhaustedException());
        assertThatThrownBy(() -> intake.read(SCOPE, new OrderIntakeRequest(EMAIL, null, null)))
                .isInstanceOf(AiBudgetExhaustedException.class);
    }

    @Test
    @DisplayName("deterministic checks: past date, inverted window, unknown store, header-only order")
    void validation() {
        Extraction extraction = new Extraction(List.of(new Extraction.Order("", "", "", "Wong Benavides", "", "",
                "2026-11-20", "whenever", "14:00", "09:00", "1.200,5", "", List.of(), "", null)), null);

        OrderDraftView draft = OrderDraftBuilder.build(extraction, masters, LocalDate.of(2026, 11, 30)).get(0);

        assertThat(draft.ready()).isFalse();
        assertThat(draft.destination().status()).isEqualTo(MasterMatch.Status.UNKNOWN);
        assertThat(draft.priority()).isEqualTo(OrderPriority.NORMAL);
        assertThat(draft.declaredWeightKg()).isEqualByComparingTo(new BigDecimal("1200.5"));
        assertThat(draft.issues()).extracting(Issue::code).containsExactlyInAnyOrder("DESTINATION_UNKNOWN",
                "SERVICE_DATE_PAST", "PRIORITY_INVALID", "WINDOW_INVERTED");
        assertThat(draft.confidence()).containsEntry("destination", AiConfidence.LOW);
    }

    @Test
    @DisplayName("amounts as people write them")
    void amounts() {
        assertThat(OrderDraftBuilder.parseAmount("1,5")).isEqualByComparingTo("1.5");
        assertThat(OrderDraftBuilder.parseAmount("1,500")).isEqualByComparingTo("1500");
        assertThat(OrderDraftBuilder.parseAmount("1.500,25")).isEqualByComparingTo("1500.25");
        assertThat(OrderDraftBuilder.parseAmount("2 500")).isEqualByComparingTo("2500");
        assertThat(OrderDraftBuilder.unit("unidades")).isEqualTo("UN");
        assertThat(OrderDraftBuilder.unit("Kg.")).isEqualTo("KG");
    }
}
