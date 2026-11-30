package com.ebim.tms.intelligence.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.JsonValue;
import com.anthropic.models.beta.messages.BetaContentBlock;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaMessageParam;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.BetaTextBlock;
import com.anthropic.models.beta.messages.BetaTool;
import com.anthropic.models.beta.messages.BetaToolUseBlock;
import com.anthropic.models.beta.messages.BetaUsage;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.anthropic.services.blocking.BetaService;
import com.anthropic.services.blocking.beta.MessageService;
import com.ebim.tms.intelligence.application.AiConversationRequest;
import com.ebim.tms.intelligence.application.AiEffort;
import com.ebim.tms.intelligence.application.AiFeatures;
import com.ebim.tms.intelligence.application.AiMessage;
import com.ebim.tms.intelligence.application.AiOutcome;
import com.ebim.tms.intelligence.application.AiProperties;
import com.ebim.tms.intelligence.application.AiToolDefinition;
import com.ebim.tms.intelligence.application.AiToolResult;
import com.ebim.tms.intelligence.application.AiTurn;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The tool-use turn of the adapter (ADR-035 addendum) against a mocked SDK client: no network, no key. */
class AnthropicAiAssistAdapterToolUseTest {

    private static final AiProperties PROPERTIES = new AiProperties(true, "claude-opus-5-5", "low", 4000, 0, null,
            null, true, new AiProperties.Anthropic("test-key-not-real"));

    private static final AiToolDefinition TOOL = new AiToolDefinition("trips_status", "Trips of a day.",
            Map.of("type", "object", "properties", Map.of("date", Map.of("type", "string")), "required", List.of(),
                    "additionalProperties", false));

    private final AnthropicClient client = mock(AnthropicClient.class);
    private final MessageService messages = mock(MessageService.class);

    private AnthropicAiAssistAdapter adapter() {
        BetaService beta = mock(BetaService.class);
        when(client.beta()).thenReturn(beta);
        when(beta.messages()).thenReturn(messages);
        return new AnthropicAiAssistAdapter(PROPERTIES, new AnthropicClientFactory() {
            @Override
            public AnthropicClient create(AiProperties properties) {
                return client;
            }
        });
    }

    private static AiConversationRequest request(boolean toolsAllowed, List<AiMessage> conversation) {
        return new AiConversationRequest(AiFeatures.ASK_TMS, "system", conversation, List.of(TOOL), toolsAllowed,
                AiEffort.LOW, 1500);
    }

    private static BetaMessage message(BetaStopReason stop, List<BetaContentBlock> content, BetaMessageParam param) {
        BetaMessage message = mock(BetaMessage.class);
        BetaUsage usage = mock(BetaUsage.class);
        when(usage.inputTokens()).thenReturn(800L);
        when(usage.outputTokens()).thenReturn(120L);
        when(message.usage()).thenReturn(usage);
        when(message.stopReason()).thenReturn(Optional.ofNullable(stop));
        when(message.content()).thenReturn(content);
        when(message.toParam()).thenReturn(param);
        return message;
    }

    private static BetaContentBlock toolUse(String id, Map<String, Object> input) {
        BetaToolUseBlock use = mock(BetaToolUseBlock.class);
        when(use.id()).thenReturn(id);
        when(use.name()).thenReturn("trips_status");
        when(use._input()).thenReturn(JsonValue.from(input));
        BetaContentBlock block = mock(BetaContentBlock.class);
        when(block.toolUse()).thenReturn(Optional.of(use));
        when(block.text()).thenReturn(Optional.empty());
        return block;
    }

    private static BetaContentBlock text(String value) {
        BetaTextBlock text = mock(BetaTextBlock.class);
        when(text.text()).thenReturn(value);
        BetaContentBlock block = mock(BetaContentBlock.class);
        when(block.text()).thenReturn(Optional.of(text));
        when(block.toolUse()).thenReturn(Optional.empty());
        return block;
    }

    @Test
    @DisplayName("the turn: strict closed tools, tool_choice auto, adaptive thinking, no output schema")
    void requestShape() {
        MessageCreateParams params = adapter().conversationParams(request(true, List.of(AiMessage.user("¿qué pasa?"))));

        assertThat(params.tools()).hasValueSatisfying(tools -> assertThat(tools).singleElement().satisfies(union -> {
            BetaTool tool = union.betaTool().orElseThrow();
            assertThat(tool.name()).isEqualTo("trips_status");
            assertThat(tool.strict()).contains(true);
            assertThat(tool.inputSchema()._additionalProperties()).containsEntry("additionalProperties",
                    JsonValue.from(false));
        }));
        assertThat(params.toolChoice()).hasValueSatisfying(choice -> assertThat(choice.isAuto()).isTrue());
        assertThat(params.thinking()).hasValueSatisfying(thinking -> assertThat(thinking.isAdaptive()).isTrue());
        assertThat(params.outputConfig()).hasValueSatisfying(output -> assertThat(output.format()).isEmpty());
        assertThat(params.maxTokens()).isEqualTo(1500L);
    }

    @Test
    @DisplayName("the forced final turn sends tool_choice none (never any/tool, refused by this model)")
    void finalTurnForbidsTools() {
        MessageCreateParams params = adapter().conversationParams(request(false, List.of(AiMessage.user("x"))));
        assertThat(params.toolChoice()).hasValueSatisfying(choice -> {
            assertThat(choice.isNone()).isTrue();
            assertThat(choice.isAny()).isFalse();
            assertThat(choice.isTool()).isFalse();
        });
    }

    @Test
    @DisplayName("the assistant turn is replayed as-is and all tool results go in ONE user message, with is_error")
    void replay() {
        BetaMessageParam assistantTurn = BetaMessageParam.ofAssistant("opaque thinking + tool_use");
        List<AiMessage> conversation = new ArrayList<>(List.of(AiMessage.user("q")));
        conversation.add(new AiMessage.ProviderTurn(assistantTurn));
        conversation.add(new AiMessage.ToolResults(List.of(AiToolResult.ok("toolu_1", "{\"late\":2}"),
                AiToolResult.error("toolu_2", "out of range"))));

        MessageCreateParams params = adapter().conversationParams(request(true, conversation));

        assertThat(params.messages()).hasSize(3);
        assertThat(params.messages().get(1)).isSameAs(assistantTurn);
        String results = params.messages().get(2).toString();
        assertThat(results).contains("toolu_1", "toolu_2", "isError=true");
    }

    @Test
    @DisplayName("stop_reason tool_use: every call with its parsed input, and the turn to replay")
    void toolUseTurn() {
        BetaMessageParam param = BetaMessageParam.ofAssistant("x");
        AiTurn turn = AnthropicAiAssistAdapter.interpretTurn(message(BetaStopReason.TOOL_USE,
                List.of(text("Voy a revisar."), toolUse("toolu_1", Map.of("date", "2026-11-30")),
                        toolUse("toolu_2", Map.of())), param), "claude-opus-5-5");

        assertThat(turn.outcome()).isEqualTo(AiOutcome.OK);
        assertThat(turn.wantsTools()).isTrue();
        assertThat(turn.toolCalls()).extracting(call -> call.id()).containsExactly("toolu_1", "toolu_2");
        assertThat(turn.toolCalls().get(0).input()).containsEntry("date", "2026-11-30");
        assertThat(turn.providerTurn()).isSameAs(param);
        assertThat(turn.totalTokens()).isEqualTo(920);
    }

    @Test
    @DisplayName("refusal or max_tokens with a tool_use block: no call is surfaced")
    void refusedTurnRunsNothing() {
        AiTurn refused = AnthropicAiAssistAdapter.interpretTurn(message(BetaStopReason.REFUSAL,
                List.of(toolUse("toolu_1", Map.of())), null), "m");
        assertThat(refused.outcome()).isEqualTo(AiOutcome.REFUSED);
        assertThat(refused.toolCalls()).isEmpty();

        AiTurn cut = AnthropicAiAssistAdapter.interpretTurn(message(BetaStopReason.MAX_TOKENS,
                List.of(toolUse("toolu_1", Map.of())), null), "m");
        assertThat(cut.outcome()).isEqualTo(AiOutcome.CUT_OFF);
        assertThat(cut.toolCalls()).isEmpty();
    }

    @Test
    @DisplayName("end_turn: the answer text; through the mocked client")
    void answer() {
        AnthropicAiAssistAdapter adapter = adapter();
        BetaMessage answer = message(BetaStopReason.END_TURN, List.of(text("**2 atrasados**")), null);
        when(messages.create(any(MessageCreateParams.class))).thenReturn(answer);

        AiTurn turn = adapter.converse(request(true, List.of(AiMessage.user("q"))));

        assertThat(turn.isOk()).isTrue();
        assertThat(turn.wantsTools()).isFalse();
        assertThat(turn.text()).isEqualTo("**2 atrasados**");
    }

    @Test
    @DisplayName("an SDK failure is FAILED, never an exception")
    void failure() {
        AnthropicAiAssistAdapter adapter = adapter();
        when(messages.create(any(MessageCreateParams.class))).thenThrow(new IllegalStateException("boom"));
        assertThat(adapter.converse(request(true, List.of(AiMessage.user("q")))).outcome())
                .isEqualTo(AiOutcome.FAILED);
    }

    @Test
    @DisplayName("the Noop adapter (AI off) answers DISABLED to a conversation too")
    void noop() {
        assertThat(new NoopAiAssistAdapter().converse(request(true, List.of(AiMessage.user("q")))).outcome())
                .isEqualTo(AiOutcome.DISABLED);
    }
}
