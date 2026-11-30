package com.ebim.tms.intelligence.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.anthropic.client.AnthropicClient;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.models.beta.messages.BetaContentBlock;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.BetaTextBlock;
import com.anthropic.models.beta.messages.BetaUsage;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.anthropic.services.blocking.BetaService;
import com.anthropic.services.blocking.beta.MessageService;
import com.ebim.tms.intelligence.application.AiAvailability;
import com.ebim.tms.intelligence.application.AiContent;
import com.ebim.tms.intelligence.application.AiEffort;
import com.ebim.tms.intelligence.application.AiFeatures;
import com.ebim.tms.intelligence.application.AiOutcome;
import com.ebim.tms.intelligence.application.AiProperties;
import com.ebim.tms.intelligence.application.AiRequest;
import com.ebim.tms.intelligence.application.AiResult;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The adapter against a mocked SDK client: no network, no key. */
class AnthropicAiAssistAdapterTest {

    private static final AiProperties PROPERTIES = new AiProperties(true, "claude-opus-5-5", "low", 4000, 0, null,
            null, true, new AiProperties.Anthropic("test-key-not-real"));

    private static final Map<String, Object> SCHEMA = Map.of("type", "object",
            "properties", Map.of("summary", Map.of("type", "string")), "required", List.of("summary"),
            "additionalProperties", false);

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

    private static BetaMessage message(BetaStopReason stop, String text) {
        BetaMessage message = mock(BetaMessage.class);
        BetaUsage usage = mock(BetaUsage.class);
        when(usage.inputTokens()).thenReturn(1200L);
        when(usage.outputTokens()).thenReturn(300L);
        when(message.usage()).thenReturn(usage);
        when(message.stopReason()).thenReturn(Optional.ofNullable(stop));
        if (text == null) {
            when(message.content()).thenReturn(List.of());
        } else {
            BetaTextBlock textBlock = mock(BetaTextBlock.class);
            when(textBlock.text()).thenReturn(text);
            BetaContentBlock block = mock(BetaContentBlock.class);
            when(block.text()).thenReturn(Optional.of(textBlock));
            when(message.content()).thenReturn(List.of(block));
        }
        return message;
    }

    @Test
    @DisplayName("the request: configured model, adaptive thinking, effort, JSON schema, fallback beta, no tools")
    void requestShape() {
        AiRequest request = new AiRequest(AiFeatures.CONTROL_TOWER_BRIEFING, "system prompt",
                List.of(AiContent.text("facts"), AiContent.image("image/jpeg", "AAAA"), AiContent.pdf("JVBE", "guia")),
                SCHEMA, AiEffort.MEDIUM, 900, null);

        MessageCreateParams params = adapter().params(request);

        assertThat(params.model().asString()).isEqualTo("claude-opus-5-5");
        assertThat(params.maxTokens()).isEqualTo(900L);
        assertThat(params.thinking()).hasValueSatisfying(thinking -> assertThat(thinking.isAdaptive()).isTrue());
        assertThat(params.outputConfig()).hasValueSatisfying(output -> {
            assertThat(output.effort()).hasValueSatisfying(effort -> assertThat(effort.asString()).isEqualTo("medium"));
            assertThat(output.format()).isPresent();
        });
        assertThat(params.tools()).isEmpty();
        assertThat(params.betas()).hasValueSatisfying(betas ->
                assertThat(betas).extracting(Object::toString).contains("server-side-fallback-2026-07-01"));
        assertThat(params.fallbacks()).isPresent();
        assertThat(params.messages()).hasSize(1);
        // One user turn with the three blocks; the image and PDF go as base64 sources.
        assertThat(params.messages().get(0).toString()).contains("image/jpeg", "application/pdf");
    }

    @Test
    @DisplayName("defaults come from the properties: low effort, max-output-tokens, free text without a schema")
    void defaults() {
        MessageCreateParams params = adapter().params(AiRequest.structured(AiFeatures.CONTROL_TOWER_BRIEFING, "s",
                "u", null, null));
        assertThat(params.maxTokens()).isEqualTo(4000L);
        assertThat(params.outputConfig()).hasValueSatisfying(output -> {
            assertThat(output.effort()).hasValueSatisfying(effort -> assertThat(effort.asString()).isEqualTo("low"));
            assertThat(output.format()).isEmpty();
        });
    }

    @Test
    @DisplayName("end_turn: the text and the provider's token counts")
    void ok() {
        AnthropicAiAssistAdapter adapter = adapter();
        BetaMessage answer = message(BetaStopReason.END_TURN, "{\"summary\":\"hola\"}");
        when(messages.create(any(MessageCreateParams.class))).thenReturn(answer);

        AiResult result = adapter.complete(AiRequest.structured(AiFeatures.CONTROL_TOWER_BRIEFING, "s", "u", SCHEMA,
                null));

        assertThat(result.outcome()).isEqualTo(AiOutcome.OK);
        assertThat(result.text()).isEqualTo("{\"summary\":\"hola\"}");
        assertThat(result.inputTokens()).isEqualTo(1200);
        assertThat(result.outputTokens()).isEqualTo(300);
    }

    @Test
    @DisplayName("refusal is checked before content: REFUSED, tokens still counted")
    void refusal() {
        AiResult result = AnthropicAiAssistAdapter.interpret(message(BetaStopReason.REFUSAL, "partial"),
                "claude-opus-5-5");
        assertThat(result.outcome()).isEqualTo(AiOutcome.REFUSED);
        assertThat(result.text()).isNull();
        assertThat(result.totalTokens()).isEqualTo(1500);
    }

    @Test
    @DisplayName("max_tokens: a half answer is TRUNCATED, never parsed")
    void truncated() {
        AiResult result = AnthropicAiAssistAdapter.interpret(message(BetaStopReason.MAX_TOKENS, "{\"summ"),
                "claude-opus-5-5");
        assertThat(result.outcome()).isEqualTo(AiOutcome.TRUNCATED);
        assertThat(result.text()).isNull();
    }

    @Test
    @DisplayName("an empty answer is FAILED")
    void empty() {
        assertThat(AnthropicAiAssistAdapter.interpret(message(BetaStopReason.END_TURN, null), "m").outcome())
                .isEqualTo(AiOutcome.FAILED);
    }

    @Test
    @DisplayName("an SDK exception becomes FAILED with the class name only")
    void providerError() {
        AnthropicAiAssistAdapter adapter = adapter();
        AnthropicServiceException failure = mock(AnthropicServiceException.class);
        when(messages.create(any(MessageCreateParams.class))).thenThrow(failure);

        AiResult result = adapter.complete(AiRequest.structured(AiFeatures.CONTROL_TOWER_BRIEFING, "s", "u", null,
                null));

        assertThat(result.outcome()).isEqualTo(AiOutcome.FAILED);
        assertThat(result.reason()).contains("AnthropicServiceException");
    }

    @Test
    @DisplayName("enabled without a key: NOT_CONFIGURED, and calls answer DISABLED without touching the network")
    void noKey() {
        AnthropicAiAssistAdapter adapter = new AnthropicAiAssistAdapter(PROPERTIES, new AnthropicClientFactory() {
            @Override
            public AnthropicClient create(AiProperties properties) {
                return null;
            }
        });
        assertThat(adapter.availability()).isEqualTo(AiAvailability.NOT_CONFIGURED);
        assertThat(adapter.complete(AiRequest.structured(AiFeatures.CONTROL_TOWER_BRIEFING, "s", "u", null, null))
                .outcome()).isEqualTo(AiOutcome.DISABLED);
    }

    @Test
    @DisplayName("the real factory builds no client without a key")
    void factoryWithoutKey() {
        assertThat(new AnthropicClientFactory().create(AiProperties.defaults())).isNull();
    }

    @Test
    @DisplayName("the real factory builds the SDK client on this classpath (Jackson/OkHttp versions agree), offline")
    void factoryWithKey() {
        AnthropicClient built = new AnthropicClientFactory().create(PROPERTIES);
        assertThat(built).isNotNull();
        // Building a request against the real client exercises the SDK's serialisation without a call.
        AnthropicAiAssistAdapter real = new AnthropicAiAssistAdapter(PROPERTIES, new AnthropicClientFactory());
        assertThat(real.availability()).isEqualTo(AiAvailability.ENABLED);
        assertThat(real.params(AiRequest.structured(AiFeatures.CONTROL_TOWER_BRIEFING, "s", "u", SCHEMA, null))
                .outputConfig()).isPresent();
        built.close();
    }
}
