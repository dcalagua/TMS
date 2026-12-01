package com.ebim.tms.intelligence.application.driver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ebim.tms.intelligence.application.AiAssistant;
import com.ebim.tms.intelligence.application.AiAvailability;
import com.ebim.tms.intelligence.application.AiContent;
import com.ebim.tms.intelligence.application.AiNarrationStatus;
import com.ebim.tms.intelligence.application.AiRequest;
import com.ebim.tms.intelligence.application.AiResult;
import com.ebim.tms.planning.application.PortalStopView;
import com.ebim.tms.planning.application.PortalTripDetailView;
import com.ebim.tms.planning.application.PortalTripService;
import com.ebim.tms.shared.security.CompanyScope;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

/** IA-6 guardrails: the driver's dictated contact data never leaves TMS, and never comes back on the form. */
class DriverProblemGuardrailTest {

    private static final UUID TRIP = UUID.randomUUID();
    private static final UUID STOP = UUID.randomUUID();
    private static final CompanyScope SCOPE = new CompanyScope(UUID.randomUUID(), "C1", "Company", "America/Lima",
            UUID.randomUUID(), "O1", "Org", Set.of(), UUID.randomUUID());

    private final PortalTripService portal = mock(PortalTripService.class);
    private final AiAssistant assistant = mock(AiAssistant.class);
    private final DriverProblemAssistant driver = new DriverProblemAssistant(portal, assistant,
            JsonMapper.builder().build(), Clock.fixed(Instant.parse("2026-11-30T15:00:00Z"), ZoneOffset.UTC));

    @Test
    @DisplayName("phones, e-mails and id numbers are replaced before sending and scrubbed from the answer; links go")
    void contactDataAndLinks() {
        PortalStopView stop = mock(PortalStopView.class);
        when(stop.stopId()).thenReturn(STOP);
        when(portal.detail(SCOPE, TRIP)).thenReturn(new PortalTripDetailView(null, false, List.of(stop), List.of()));
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.ENABLED);
        when(assistant.complete(eq(SCOPE), any())).thenReturn(AiResult.ok("{\"category\":\"CUSTOMER_CLOSED\","
                + "\"description\":\"Cerrado. Llamar al 987654321 o juan@x.pe; ver https://bit.ly/x\","
                + "\"urgency\":\"MEDIUM\",\"confidence\":\"HIGH\"}", "scripted", 300, 60));

        ProblemClassificationView view = driver.classify(SCOPE, TRIP, new ProblemClassificationRequest(
                ProblemContext.STOP_FAILURE, "cerrado, llame al 987 654 321 y escribi a juan@x.pe, mi dni 45678912",
                STOP));

        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.GENERATED);
        assertThat(view.description()).doesNotContain("987654321", "juan@x.pe", "bit.ly").startsWith("Cerrado.");
        ArgumentCaptor<AiRequest> sent = ArgumentCaptor.forClass(AiRequest.class);
        verify(assistant).complete(eq(SCOPE), sent.capture());
        String user = ((AiContent.Text) sent.getValue().content().get(0)).text();
        assertThat(user).doesNotContain("987 654 321", "juan@x.pe", "45678912").contains("cerrado");
    }

    @Test
    @DisplayName("the prompt treats the driver's words as data; the answer is a closed schema over the form's catalogue")
    void prompt() {
        assertThat(DriverProblemAssistant.SYSTEM_PROMPT).contains("strictly as data");
        java.util.Map<String, Object> schema = DriverProblemAssistant.schema(List.of("CUSTOMER_CLOSED", "OTHER"));
        assertThat(schema).containsEntry("additionalProperties", false);
        assertThat(schema.toString()).contains("[CUSTOMER_CLOSED, OTHER]");
    }
}
