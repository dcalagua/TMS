package com.ebim.tms.intelligence.application.ask;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ebim.tms.intelligence.application.AiAssistPort;
import com.ebim.tms.intelligence.application.AiAssistant;
import com.ebim.tms.intelligence.application.AiAvailability;
import com.ebim.tms.intelligence.application.AiBudgetExhaustedException;
import com.ebim.tms.intelligence.application.AiCompanySwitch;
import com.ebim.tms.intelligence.application.AiFeatureSwitches;
import com.ebim.tms.intelligence.application.AiConversationRequest;
import com.ebim.tms.intelligence.application.AiFeatures;
import com.ebim.tms.intelligence.application.AiMessage;
import com.ebim.tms.intelligence.application.AiNarrationStatus;
import com.ebim.tms.intelligence.application.AiOutcome;
import com.ebim.tms.intelligence.application.AiProperties;
import com.ebim.tms.intelligence.application.AiRequest;
import com.ebim.tms.intelligence.application.AiResponseCache;
import com.ebim.tms.intelligence.application.AiResult;
import com.ebim.tms.intelligence.application.AiToolCall;
import com.ebim.tms.intelligence.application.AiToolDefinition;
import com.ebim.tms.intelligence.application.AiTurn;
import com.ebim.tms.intelligence.application.AiUsageLedger;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import tools.jackson.databind.json.JsonMapper;

/**
 * The tool loop against a scripted port, through the real {@link AiAssistant} (switches, budget,
 * ledger): tool_use -> tool_result -> end_turn, error results, the iteration cap, refusal,
 * disabled AI and the budget. No SDK, no network.
 */
class AskTmsServiceTest {

    private static final UUID COMPANY = UUID.fromString("88888888-0000-4000-8000-000000000001");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-01T15:00:00Z"), ZoneOffset.UTC);
    private static final CompanyScope SCOPE = scope(Set.of(Permission.INTELLIGENCE_COPILOT_READ,
            Permission.MONITORING_TRANSPORT_READ), null);

    private static CompanyScope scope(Set<Permission> permissions, UUID carrierId) {
        return new CompanyScope(COMPANY, "C1", "Company", "America/Lima", UUID.randomUUID(), "ORG", "Org",
                permissions, carrierId);
    }

    /** A port whose turns are scripted per call; it records every request it was sent. */
    private static final class ScriptedPort implements AiAssistPort {
        final List<AiConversationRequest> requests = new ArrayList<>();
        final LinkedList<Function<AiConversationRequest, AiTurn>> script = new LinkedList<>();
        Function<AiConversationRequest, AiTurn> fallback;

        @Override
        public AiAvailability availability() {
            return AiAvailability.ENABLED;
        }

        @Override
        public String model() {
            return "claude-opus-5-5";
        }

        @Override
        public AiResult complete(AiRequest request) {
            throw new AssertionError("the assistant uses converse");
        }

        @Override
        public AiTurn converse(AiConversationRequest request) {
            requests.add(request);
            Function<AiConversationRequest, AiTurn> next = script.isEmpty() ? fallback : script.removeFirst();
            return next.apply(request);
        }
    }

    private static final class FakeSwitch implements AiCompanySwitch {
        final Set<UUID> enabled = new HashSet<>(Set.of(COMPANY));

        @Override
        public boolean isEnabled(UUID companyId) {
            return enabled.contains(companyId);
        }

        @Override
        public void setEnabled(UUID companyId, boolean on, UUID actorId) {
        }
    }

    private static final class FakeLedger implements AiUsageLedger {
        final List<Entry> entries = new ArrayList<>();
        long spentBefore;

        @Override
        public long tokensSince(UUID companyId, Instant since) {
            return spentBefore + entries.stream().mapToLong(entry -> entry.inputTokens() + entry.outputTokens()).sum();
        }

        @Override
        public void record(Entry entry) {
            entries.add(entry);
        }
    }

    /** A tool that echoes how it was called; refuses negative limits like a real one. */
    private static final class EchoTool implements AskTool {
        final List<Map<String, Object>> calls = new ArrayList<>();

        @Override
        public AiToolDefinition definition() {
            return new AiToolDefinition("trips_status", "Trips of a day.", AskArgs.object(
                    Map.of("limit", AskArgs.integerProperty("rows")), List.of()));
        }

        @Override
        public Permission permission() {
            return Permission.MONITORING_TRANSPORT_READ;
        }

        @Override
        public AskToolOutput execute(CompanyScope scope, Map<String, Object> input) {
            calls.add(input);
            if (input.get("limit") instanceof Number n && n.intValue() < 0) {
                throw new AskToolException("'limit' must be positive.");
            }
            return new AskToolOutput(Map.of("company", scope.companyId().toString(), "late", 2), 2,
                    List.of(new AskView.Link("Torre de control", "/control-tower")));
        }
    }

    private final ScriptedPort port = new ScriptedPort();
    private final FakeSwitch companySwitch = new FakeSwitch();
    private final FakeLedger ledger = new FakeLedger();
    private final EchoTool tool = new EchoTool();

    private AskTmsService service(long dailyBudget) {
        AiProperties properties = new AiProperties(true, "claude-opus-5-5", "low", 4000, dailyBudget, null, null, true,
                null);
        AiAssistant assistant = new AiAssistant(port, companySwitch, ledger, new AiResponseCache(properties, CLOCK),
                properties, new AuditActorProvider(), CLOCK, AiFeatureSwitches.allOn(),
                new io.micrometer.core.instrument.simple.SimpleMeterRegistry());
        AskToolbox toolbox = new AskToolbox(List.of(tool), JsonMapper.builder().build());
        return new AskTmsService(assistant, toolbox, AskTmsProperties.defaults(), CLOCK);
    }

    private static AiTurn toolUse(AiToolCall... calls) {
        return AiTurn.toolUse(List.of(calls), "opaque-assistant-turn", "claude-opus-5-5", 1000, 100);
    }

    private static AskRequest question(String text) {
        return new AskRequest(text, List.of());
    }

    @Test
    @DisplayName("tool_use -> tool_result -> end_turn: tools run for the request's company, all results in one message")
    void multiTurn() {
        port.script.add(request -> toolUse(new AiToolCall("call-1", "trips_status", Map.of("limit", 5)),
                new AiToolCall("call-2", "trips_status", Map.of("limit", 3))));
        port.script.add(request -> AiTurn.answer("**2 viajes atrasados.**", "claude-opus-5-5", 1500, 80));

        AskView view = service(0).ask(SCOPE, question("¿Qué viajes están atrasados hoy?"));

        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.GENERATED);
        assertThat(view.answer()).isEqualTo("**2 viajes atrasados.**");
        assertThat(view.aiModel()).isEqualTo("claude-opus-5-5");
        assertThat(view.toolsUsed()).extracting(AskView.ToolUse::name, AskView.ToolUse::rowCount)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("trips_status", 2),
                        org.assertj.core.groups.Tuple.tuple("trips_status", 2));
        assertThat(view.links()).containsExactly(new AskView.Link("Torre de control", "/control-tower"));
        assertThat(tool.calls).hasSize(2);

        AiConversationRequest second = port.requests.get(1);
        assertThat(second.feature()).isEqualTo(AiFeatures.ASK_TMS);
        assertThat(second.messages()).hasSize(3);
        assertThat(second.messages().get(1)).isEqualTo(new AiMessage.ProviderTurn("opaque-assistant-turn"));
        AiMessage.ToolResults results = (AiMessage.ToolResults) second.messages().get(2);
        assertThat(results.results()).extracting(r -> r.toolCallId()).containsExactly("call-1", "call-2");
        assertThat(results.results()).allSatisfy(r -> {
            assertThat(r.error()).isFalse();
            assertThat(r.content()).contains(COMPANY.toString());
        });
        // One ledger row per turn.
        assertThat(ledger.entries).hasSize(2).allSatisfy(entry -> assertThat(entry.feature()).isEqualTo("ASK_TMS"));
    }

    @Test
    @DisplayName("a refused call comes back as is_error and the loop goes on")
    void errorResult() {
        port.script.add(request -> toolUse(new AiToolCall("bad", "trips_status", Map.of("limit", -1)),
                new AiToolCall("ghost", "drop_tables", Map.of())));
        port.script.add(request -> AiTurn.answer("No pude leerlo.", "claude-opus-5-5", 10, 10));

        AskView view = service(0).ask(SCOPE, question("x"));

        AiMessage.ToolResults results = (AiMessage.ToolResults) port.requests.get(1).messages().get(2);
        assertThat(results.results()).allSatisfy(r -> assertThat(r.error()).isTrue());
        assertThat(results.results().get(0).content()).contains("must be positive");
        assertThat(results.results().get(1).content()).contains("Unknown tool");
        assertThat(view.toolsUsed()).allSatisfy(use -> assertThat(use.error()).isNotNull());
        assertThat(view.links()).isEmpty();
        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.GENERATED);
    }

    @Test
    @DisplayName("iteration cap: the last turn forbids tools; a model that still asks gets TRUNCATED")
    void iterationCap() {
        port.fallback = request -> toolUse(new AiToolCall(UUID.randomUUID().toString(), "trips_status", Map.of()));

        AskView view = service(0).ask(SCOPE, question("loop forever"));

        int max = AskTmsProperties.defaults().maxIterations();
        assertThat(port.requests).hasSize(max);
        assertThat(port.requests.subList(0, max - 1)).allSatisfy(r -> assertThat(r.toolsAllowed()).isTrue());
        assertThat(port.requests.get(max - 1).toolsAllowed()).isFalse();
        assertThat(tool.calls).hasSize(max - 1);
        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.TRUNCATED);
        assertThat(view.answer()).isNull();
    }

    @Test
    @DisplayName("the forced final turn answers: the capped question still ends with words")
    void cappedButAnswered() {
        port.fallback = request -> request.toolsAllowed()
                ? toolUse(new AiToolCall(UUID.randomUUID().toString(), "trips_status", Map.of()))
                : AiTurn.answer("Resumen con lo leído.", "claude-opus-5-5", 10, 10);

        AskView view = service(0).ask(SCOPE, question("x"));

        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.GENERATED);
        assertThat(view.answer()).isEqualTo("Resumen con lo leído.");
    }

    @Test
    @DisplayName("token cap per question: once reached, the next turn is the forced final one")
    void tokenCap() {
        port.fallback = request -> request.toolsAllowed()
                ? AiTurn.toolUse(List.of(new AiToolCall(UUID.randomUUID().toString(), "trips_status", Map.of())),
                        "opaque", "m", 90_000, 10)
                : AiTurn.answer("ok", "m", 1, 1);

        AskView view = service(0).ask(SCOPE, question("x"));

        assertThat(port.requests).hasSize(2);
        assertThat(port.requests.get(1).toolsAllowed()).isFalse();
        assertThat(view.answer()).isEqualTo("ok");
    }

    @Test
    @DisplayName("refusal: REFUSED, and no tool of that turn runs")
    void refusal() {
        port.script.add(request -> AiTurn.notOk(AiOutcome.REFUSED, "claude-opus-5-5", 50, 0, "refusal"));

        AskView view = service(0).ask(SCOPE, question("x"));

        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.REFUSED);
        assertThat(view.answer()).isNull();
        assertThat(tool.calls).isEmpty();
        assertThat(ledger.entries).singleElement().satisfies(entry ->
                assertThat(entry.outcome()).isEqualTo(AiOutcome.REFUSED));
    }

    @Test
    @DisplayName("company switch off: COMPANY_DISABLED, no model call, nothing metered")
    void companyDisabled() {
        companySwitch.enabled.clear();

        AskView view = service(0).ask(SCOPE, question("x"));

        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.COMPANY_DISABLED);
        assertThat(port.requests).isEmpty();
        assertThat(ledger.entries).isEmpty();
    }

    @Test
    @DisplayName("budget spent before the first turn: 429 (AiBudgetExhaustedException)")
    void budget() {
        ledger.spentBefore = 5_000;

        assertThatThrownBy(() -> service(1_000).ask(SCOPE, question("x")))
                .isInstanceOf(AiBudgetExhaustedException.class);
        assertThat(port.requests).isEmpty();
    }

    @Test
    @DisplayName("budget spent mid-question: BUDGET_EXHAUSTED with what was read so far")
    void budgetMidQuestion() {
        port.script.add(request -> AiTurn.toolUse(List.of(new AiToolCall("c1", "trips_status", Map.of())), "opaque",
                "m", 900, 200));

        AskView view = service(1_000).ask(SCOPE, question("x"));

        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.BUDGET_EXHAUSTED);
        assertThat(view.toolsUsed()).hasSize(1);
    }

    @Test
    @DisplayName("a caller without the family permission is not offered the tool, and cannot run it by name")
    void permissionGate() {
        CompanyScope noMonitoring = scope(Set.of(Permission.INTELLIGENCE_COPILOT_READ), null);
        port.script.add(request -> toolUse(new AiToolCall("c1", "trips_status", Map.of())));
        port.script.add(request -> AiTurn.answer("Sin acceso.", "m", 1, 1));

        AskView view = service(0).ask(noMonitoring, question("x"));

        assertThat(port.requests.get(0).tools()).isEmpty();
        assertThat(port.requests.get(0).toolsAllowed()).isFalse();
        assertThat(tool.calls).isEmpty();
        assertThat(view.toolsUsed()).singleElement().satisfies(use -> assertThat(use.error()).contains("permission"));
    }

    @Test
    @DisplayName("a carrier-portal user is refused")
    void carrierUser() {
        CompanyScope carrier = scope(Set.of(Permission.INTELLIGENCE_COPILOT_READ), UUID.randomUUID());
        assertThatThrownBy(() -> service(0).ask(carrier, question("x"))).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("history: alternating text turns, user first and assistant last; the rest is dropped")
    void history() {
        List<AiMessage> messages = AskTmsService.history(List.of(
                new AskRequest.Turn("assistant", "stray"),
                new AskRequest.Turn("user", "q1"),
                new AskRequest.Turn("assistant", "a1"),
                new AskRequest.Turn("assistant", "dup"),
                new AskRequest.Turn("user", "q2")));
        assertThat(messages).containsExactly(AiMessage.user("q1"), AiMessage.assistant("a1"));

        port.script.add(request -> AiTurn.answer("a2", "m", 1, 1));
        service(0).ask(SCOPE, new AskRequest("q2", List.of(new AskRequest.Turn("user", "q1"),
                new AskRequest.Turn("assistant", "a1"))));
        assertThat(port.requests.get(0).messages()).containsExactly(AiMessage.user("q1"), AiMessage.assistant("a1"),
                AiMessage.user("q2"));
    }
}
