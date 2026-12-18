package com.ebim.tms.intelligence.application.copilot;

import static org.assertj.core.api.Assertions.assertThat;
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
import com.ebim.tms.intelligence.domain.AiNarrationStatus;
import com.ebim.tms.intelligence.domain.AiOutcome;
import com.ebim.tms.intelligence.domain.AiResult;
import com.ebim.tms.intelligence.domain.copilot.FindingCode;
import com.ebim.tms.planning.domain.TripExceptionType;
import com.ebim.tms.shared.security.CompanyScope;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ControlTowerBriefingServiceTest {

    private static final CompanyScope SCOPE = new CompanyScope(UUID.randomUUID(), "C1", "Company", "America/Lima",
            UUID.randomUUID(), "ORG", "Org", Set.of());

    private final CopilotFactCollector collector = mock(CopilotFactCollector.class);
    private final AiAssistant assistant = mock(AiAssistant.class);
    private final ControlTowerBriefingService service = new ControlTowerBriefingService(collector,
            new BriefingNarrator(JsonMapper.builder().build()), assistant);

    private void busyDay() {
        when(collector.collect(SCOPE, CopilotFixtures.DAY)).thenReturn(CopilotFixtures.facts(CopilotFixtures.tower(
                CopilotFixtures.summary(1, 0, 0L, 0),
                List.of(CopilotFixtures.exception("SH-1", TripExceptionType.VEHICLE_BREAKDOWN)),
                List.of(CopilotFixtures.stop("SH-2", 1, 30L)), List.of(), List.of())));
    }

    @Test
    @DisplayName("AI off: the ranked findings, no narration, no call")
    void aiOff() {
        busyDay();
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.INSTALLATION_DISABLED);

        BriefingView view = service.briefing(SCOPE, CopilotFixtures.DAY);

        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.INSTALLATION_DISABLED);
        assertThat(view.summary()).isNull();
        assertThat(view.findings()).extracting(BriefingView.FindingView::code)
                .containsExactly(FindingCode.OPEN_EXCEPTIONS, FindingCode.STOPS_PAST_WINDOW, FindingCode.TRIPS_OVERDUE);
        assertThat(view.findings()).allSatisfy(finding -> assertThat(finding.whatToDo()).isNull());
        verify(assistant, never()).complete(any(), any());
    }

    @Test
    @DisplayName("AI on: the model's words are attached to the rules' findings, in the rules' order")
    void aiOn() {
        busyDay();
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.ENABLED);
        when(assistant.complete(eq(SCOPE), any())).thenReturn(AiResult.ok("""
                {"summary":"Una avería en SH-1 es lo primero.",
                 "findings":[
                   {"code":"TRIPS_OVERDUE","whyItMatters":"Un envío no salió.","whatToDo":"Confirme la salida."},
                   {"code":"OPEN_EXCEPTIONS","whyItMatters":"Hay una avería.","whatToDo":"Envíe un vehículo de rescate."}]}""",
                "claude-opus-5-5", 1000, 200));

        BriefingView view = service.briefing(SCOPE, CopilotFixtures.DAY);

        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.GENERATED);
        assertThat(view.summary()).isEqualTo("Una avería en SH-1 es lo primero.");
        assertThat(view.findings().get(0).code()).isEqualTo(FindingCode.OPEN_EXCEPTIONS);
        assertThat(view.findings().get(0).whatToDo()).isEqualTo("Envíe un vehículo de rescate.");
        assertThat(view.findings().get(1).whatToDo()).isNull();
        assertThat(view.aiModel()).isEqualTo("claude-opus-5-5");
    }

    @Test
    @DisplayName("model failure or garbage: the findings survive with FAILED")
    void failure() {
        busyDay();
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.ENABLED);
        when(assistant.complete(eq(SCOPE), any())).thenReturn(AiResult.ok("not json", "m", 1, 1));
        assertThat(service.briefing(SCOPE, CopilotFixtures.DAY).aiStatus()).isEqualTo(AiNarrationStatus.FAILED);

        when(assistant.complete(eq(SCOPE), any())).thenReturn(AiResult.notOk(AiOutcome.CUT_OFF, "m", 1, 1, "max"));
        BriefingView view = service.briefing(SCOPE, CopilotFixtures.DAY);
        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.TRUNCATED);
        assertThat(view.findings()).hasSize(3);
    }

    @Test
    @DisplayName("a spent budget degrades the briefing instead of failing it")
    void budget() {
        busyDay();
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.ENABLED);
        when(assistant.complete(eq(SCOPE), any())).thenThrow(new AiBudgetExhaustedException());

        BriefingView view = service.briefing(SCOPE, CopilotFixtures.DAY);

        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.BUDGET_EXHAUSTED);
        assertThat(view.findings()).hasSize(3);
    }

    @Test
    @DisplayName("nothing found: no call, NOTHING_TO_NARRATE")
    void quiet() {
        when(collector.collect(SCOPE, CopilotFixtures.DAY)).thenReturn(CopilotFixtures.quiet());
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.ENABLED);

        assertThat(service.briefing(SCOPE, CopilotFixtures.DAY).aiStatus())
                .isEqualTo(AiNarrationStatus.NOTHING_TO_NARRATE);
        verify(assistant, never()).complete(any(), any());
    }
}
