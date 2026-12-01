package com.ebim.tms.intelligence.application.ask;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ebim.tms.intelligence.application.AiAssistant;
import com.ebim.tms.intelligence.application.AiAvailability;
import com.ebim.tms.intelligence.application.AiNarrationStatus;
import com.ebim.tms.intelligence.application.AiToolCall;
import com.ebim.tms.intelligence.application.AiToolDefinition;
import com.ebim.tms.intelligence.application.AiTurn;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** «Pregúntale al TMS» guardrails: no model-written link reaches the screen, and a question has a wall-clock bound. */
class AskTmsGuardrailTest {

    private static final CompanyScope SCOPE = new CompanyScope(UUID.randomUUID(), "C1", "Company", "America/Lima",
            UUID.randomUUID(), "O1", "Org", Set.of(Permission.MONITORING_TRANSPORT_READ));

    private final AiAssistant assistant = mock(AiAssistant.class);

    private static final AskTool TOOL = new AskTool() {
        @Override
        public AiToolDefinition definition() {
            return new AiToolDefinition("trips_status", "Trips of a day.", AskArgs.object(Map.of(), List.of()));
        }

        @Override
        public Permission permission() {
            return Permission.MONITORING_TRANSPORT_READ;
        }

        @Override
        public AskToolOutput execute(CompanyScope scope, Map<String, Object> input) {
            return new AskToolOutput(Map.of("late", 2), 1, List.of());
        }
    };

    /** Every reading of the time moves it forward: a slow provider, simulated. */
    private static final class SlowClock extends Clock {
        private final AtomicInteger reads = new AtomicInteger();
        private final Duration step;

        SlowClock(Duration step) {
            this.step = step;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.parse("2026-11-30T15:00:00Z").plus(step.multipliedBy(reads.getAndIncrement()));
        }
    }

    private AskTmsService service(Clock clock) {
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.ENABLED);
        return new AskTmsService(assistant, new AskToolbox(List.of(TOOL), JsonMapper.builder().build()),
                AskTmsProperties.defaults(), clock);
    }

    @Test
    @DisplayName("a link the model wrote (an injected one, say) is removed from the answer")
    void linksRemoved() {
        AskTmsService service = service(Clock.fixed(Instant.parse("2026-11-30T15:00:00Z"), ZoneOffset.UTC));
        when(assistant.converse(eq(SCOPE), any())).thenReturn(AiTurn.answer(
                "Hay 2 viajes tarde. Confirme en [este enlace](https://phish.example/x) o https://phish.example/y",
                "claude-opus-5-5", 100, 20));

        AskView view = service.ask(SCOPE, new AskRequest("¿Viajes tarde?", List.of()));

        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.GENERATED);
        assertThat(view.answer()).doesNotContain("phish.example").contains("Hay 2 viajes tarde", "este enlace");
    }

    @Test
    @DisplayName("past tms.ai.ask.max-duration no further turn starts: TRUNCATED, with the tools already read")
    void deadline() {
        AskTmsService service = service(new SlowClock(Duration.ofSeconds(200)));
        when(assistant.converse(eq(SCOPE), any())).thenReturn(AiTurn.toolUse(
                List.of(new AiToolCall("toolu_1", "trips_status", Map.of())), "turn", "claude-opus-5-5", 100, 20));

        AskView view = service.ask(SCOPE, new AskRequest("¿Viajes tarde?", List.of()));

        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.TRUNCATED);
        assertThat(view.toolsUsed()).extracting(AskView.ToolUse::name).containsExactly("trips_status");
        verify(assistant, times(1)).converse(eq(SCOPE), any());
    }

    @Test
    @DisplayName("the operator's kill switch for ASK_TMS answers FEATURE_DISABLED before any turn")
    void killSwitch() {
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.FEATURE_DISABLED);
        AskTmsService service = new AskTmsService(assistant, new AskToolbox(List.of(TOOL), JsonMapper.builder().build()),
                AskTmsProperties.defaults(), Clock.systemUTC());

        AskView view = service.ask(SCOPE, new AskRequest("¿Viajes tarde?", List.of()));

        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.FEATURE_DISABLED);
        verify(assistant, times(0)).converse(any(), any());
    }

    @Test
    @DisplayName("the eight tools are reads: each needs a :read permission")
    void toolsAreReadOnly() {
        assertThat(com.ebim.tms.intelligence.application.ask.AskTmsEvalSubject.productionTools())
                .hasSize(8)
                .allSatisfy(tool -> assertThat(tool.permission().code()).endsWith(":read"));
    }
}
