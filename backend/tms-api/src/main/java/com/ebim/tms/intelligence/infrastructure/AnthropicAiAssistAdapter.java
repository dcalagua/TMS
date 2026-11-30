package com.ebim.tms.intelligence.infrastructure;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.AnthropicException;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaBase64ImageSource;
import com.anthropic.models.beta.messages.BetaBase64PdfSource;
import com.anthropic.models.beta.messages.BetaContentBlock;
import com.anthropic.models.beta.messages.BetaContentBlockParam;
import com.anthropic.models.beta.messages.BetaJsonOutputFormat;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaMessageParam;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaRequestDocumentBlock;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.BetaTextBlock;
import com.anthropic.models.beta.messages.BetaThinkingConfigAdaptive;
import com.anthropic.models.beta.messages.BetaTool;
import com.anthropic.models.beta.messages.BetaToolChoiceAuto;
import com.anthropic.models.beta.messages.BetaToolChoiceNone;
import com.anthropic.models.beta.messages.BetaToolResultBlockParam;
import com.anthropic.models.beta.messages.BetaToolUseBlock;
import com.anthropic.models.beta.messages.BetaUsage;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.ebim.tms.intelligence.application.AiAssistPort;
import com.ebim.tms.intelligence.application.AiAvailability;
import com.ebim.tms.intelligence.application.AiContent;
import com.ebim.tms.intelligence.application.AiConversationRequest;
import com.ebim.tms.intelligence.application.AiEffort;
import com.ebim.tms.intelligence.application.AiMessage;
import com.ebim.tms.intelligence.application.AiOutcome;
import com.ebim.tms.intelligence.application.AiProperties;
import com.ebim.tms.intelligence.application.AiRequest;
import com.ebim.tms.intelligence.application.AiResult;
import com.ebim.tms.intelligence.application.AiToolCall;
import com.ebim.tms.intelligence.application.AiToolDefinition;
import com.ebim.tms.intelligence.application.AiToolResult;
import com.ebim.tms.intelligence.application.AiTurn;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * Claude through the official Anthropic Java SDK (ADR-035). Exists only when
 * {@code tms.ai.enabled=true}; then it wins over {@link NoopAiAssistAdapter} by {@code @Primary}.
 *
 * <h2>What a request looks like</h2>
 * <ul>
 *   <li>{@code tms.ai.model} ({@code claude-opus-5-5} by default). No temperature, no top_p, no
 *       thinking budget, no assistant prefill;</li>
 *   <li>adaptive thinking, with depth set by {@code output_config.effort} (low for narration);</li>
 *   <li>structured output ({@code output_config.format}, a JSON schema) whenever the feature's
 *       answer is parsed - which is every feature so far;</li>
 *   <li>{@link #complete}: <b>no tools</b> - the model words facts it is given;</li>
 *   <li>{@link #converse}: only the read-only tools the feature passes, always {@code strict: true},
 *       {@code tool_choice: auto} ({@code any}/{@code tool} are refused by this model family) or
 *       {@code none} for a forced final answer. The adapter runs no tool: it reports the calls and
 *       the application runs them under the caller's permissions (ADR-035 addendum);</li>
 *   <li>the server-side refusal fallback ({@code fallbacks: "default"}, beta
 *       {@code server-side-fallback-2026-07-01}) unless {@code tms.ai.server-side-fallback=false}. That
 *       is why the beta messages endpoint is used.</li>
 * </ul>
 *
 * <h2>What is checked before content is read</h2>
 * The stop reason: {@code refusal} becomes {@link AiOutcome#REFUSED}, {@code max_tokens} becomes
 * {@link AiOutcome#TRUNCATED} (a half JSON is not an answer), anything unexpected {@link AiOutcome#FAILED}.
 *
 * <h2>What is never logged</h2>
 * The prompt, the response, and the key. A failure logs the exception's class name only - an
 * SDK error message can echo request content.
 */
@Component
@Primary
@ConditionalOnProperty(prefix = "tms.ai", name = "enabled", havingValue = "true")
public class AnthropicAiAssistAdapter implements AiAssistPort {

    private static final Logger log = LoggerFactory.getLogger(AnthropicAiAssistAdapter.class);

    private final AiProperties properties;
    private final AnthropicClient client;

    public AnthropicAiAssistAdapter(AiProperties properties, AnthropicClientFactory clientFactory) {
        this.properties = properties;
        this.client = clientFactory.create(properties);
        if (client == null) {
            log.warn("tms.ai.enabled=true but no Anthropic API key is configured (TMS_AI_ANTHROPIC_API_KEY): "
                    + "AI assistance reports itself NOT_CONFIGURED");
        }
    }

    @Override
    public AiAvailability availability() {
        return client == null ? AiAvailability.NOT_CONFIGURED : AiAvailability.ENABLED;
    }

    @Override
    public String model() {
        return properties.model();
    }

    @Override
    public AiResult complete(AiRequest request) {
        if (client == null) {
            return AiResult.disabled(AiAvailability.NOT_CONFIGURED.name());
        }
        BetaMessage message;
        try {
            message = client.beta().messages().create(params(request));
        } catch (AnthropicException failed) {
            log.warn("Anthropic call failed for feature {}: {}", request.feature(), failed.getClass().getSimpleName());
            return AiResult.notOk(AiOutcome.FAILED, model(), 0, 0, failed.getClass().getSimpleName());
        } catch (RuntimeException failed) {
            log.warn("Anthropic call failed for feature {}: {}", request.feature(), failed.getClass().getSimpleName());
            return AiResult.notOk(AiOutcome.FAILED, model(), 0, 0, failed.getClass().getSimpleName());
        }
        return interpret(message, model());
    }

    /** The request, exactly as sent. Package-private so the shape is asserted without a network. */
    MessageCreateParams params(AiRequest request) {
        AiEffort effort = request.effort() == null ? properties.defaultEffort() : request.effort();
        BetaOutputConfig.Builder output = BetaOutputConfig.builder().effort(effort(effort));
        if (request.responseSchema() != null) {
            output.format(BetaJsonOutputFormat.builder().schema(schema(request.responseSchema())).build());
        }
        long maxTokens = request.maxOutputTokens() == null ? properties.maxOutputTokens() : request.maxOutputTokens();

        MessageCreateParams.Builder builder = MessageCreateParams.builder()
                .model(properties.model())
                .maxTokens(maxTokens)
                .thinking(BetaThinkingConfigAdaptive.builder().build())
                .outputConfig(output.build())
                .system(request.systemPrompt())
                .addUserMessageOfContentBlockParams(blocks(request.content()));
        if (properties.serverSideFallback()) {
            builder.addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01).fallbacksDefault();
        }
        return builder.build();
    }

    @Override
    public AiTurn converse(AiConversationRequest request) {
        if (client == null) {
            return AiTurn.disabled(AiAvailability.NOT_CONFIGURED.name());
        }
        BetaMessage message;
        try {
            message = client.beta().messages().create(conversationParams(request));
        } catch (RuntimeException failed) {
            log.warn("Anthropic call failed for feature {}: {}", request.feature(), failed.getClass().getSimpleName());
            return AiTurn.notOk(AiOutcome.FAILED, model(), 0, 0, failed.getClass().getSimpleName());
        }
        return interpretTurn(message, model());
    }

    /** One conversation turn, exactly as sent. Package-private so the shape is asserted offline. */
    MessageCreateParams conversationParams(AiConversationRequest request) {
        AiEffort effort = request.effort() == null ? properties.defaultEffort() : request.effort();
        long maxTokens = request.maxOutputTokens() == null ? properties.maxOutputTokens() : request.maxOutputTokens();
        MessageCreateParams.Builder builder = MessageCreateParams.builder()
                .model(properties.model())
                .maxTokens(maxTokens)
                .thinking(BetaThinkingConfigAdaptive.builder().build())
                .outputConfig(BetaOutputConfig.builder().effort(effort(effort)).build())
                .system(request.systemPrompt())
                .messages(request.messages().stream().map(AnthropicAiAssistAdapter::message).toList());
        if (!request.tools().isEmpty()) {
            request.tools().forEach(tool -> builder.addTool(tool(tool)));
            if (request.toolsAllowed()) {
                builder.toolChoice(BetaToolChoiceAuto.builder().build());
            } else {
                builder.toolChoice(BetaToolChoiceNone.builder().build());
            }
        }
        if (properties.serverSideFallback()) {
            builder.addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01).fallbacksDefault();
        }
        return builder.build();
    }

    /**
     * Stop reason first, content second - and a refused or truncated turn never yields its tool
     * calls, because a cut-off call can parse as a valid but partial one.
     */
    static AiTurn interpretTurn(BetaMessage message, String configuredModel) {
        BetaUsage usage = message.usage();
        long in = usage == null ? 0 : usage.inputTokens();
        long out = usage == null ? 0 : usage.outputTokens();
        String model = Optional.ofNullable(message.model()).map(Object::toString).orElse(configuredModel);

        BetaStopReason reason = message.stopReason().orElse(null);
        if (BetaStopReason.REFUSAL.equals(reason)) {
            return AiTurn.notOk(AiOutcome.REFUSED, model, in, out, "refusal");
        }
        if (BetaStopReason.MAX_TOKENS.equals(reason) || BetaStopReason.MODEL_CONTEXT_WINDOW_EXCEEDED.equals(reason)) {
            return AiTurn.notOk(AiOutcome.TRUNCATED, model, in, out, reason.asString());
        }
        if (BetaStopReason.TOOL_USE.equals(reason)) {
            List<AiToolCall> calls = new ArrayList<>();
            for (BetaContentBlock block : message.content()) {
                block.toolUse().ifPresent(use -> calls.add(new AiToolCall(use.id(), use.name(), input(use))));
            }
            if (calls.isEmpty()) {
                return AiTurn.notOk(AiOutcome.FAILED, model, in, out, "tool_use without a call");
            }
            return AiTurn.toolUse(calls, message.toParam(), model, in, out);
        }
        if (reason != null && !BetaStopReason.END_TURN.equals(reason) && !BetaStopReason.STOP_SEQUENCE.equals(reason)) {
            return AiTurn.notOk(AiOutcome.FAILED, model, in, out, "unexpected stop: " + reason.asString());
        }
        String text = message.content().stream()
                .map(BetaContentBlock::text)
                .flatMap(Optional::stream)
                .map(BetaTextBlock::text)
                .collect(Collectors.joining());
        if (text.isBlank()) {
            return AiTurn.notOk(AiOutcome.FAILED, model, in, out, "empty answer");
        }
        return AiTurn.answer(text, model, in, out);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> input(BetaToolUseBlock use) {
        try {
            Object parsed = use._input().convert(Map.class);
            return parsed instanceof Map<?, ?> map ? new LinkedHashMap<>((Map<String, Object>) map) : Map.of();
        } catch (RuntimeException unreadable) {
            // The tool validates its own input and answers an error result; an unreadable input is
            // just an empty one to it.
            return Map.of();
        }
    }

    private static BetaMessageParam message(AiMessage message) {
        return switch (message) {
            case AiMessage.UserText user -> BetaMessageParam.ofUser(user.text());
            case AiMessage.AssistantText assistant -> BetaMessageParam.ofAssistant(assistant.text());
            case AiMessage.ProviderTurn turn -> {
                if (turn.providerTurn() instanceof BetaMessageParam param) {
                    yield param;
                }
                throw new IllegalArgumentException("not an Anthropic assistant turn");
            }
            case AiMessage.ToolResults results -> BetaMessageParam.ofUserOfContentBlockParams(
                    results.results().stream().map(AnthropicAiAssistAdapter::toolResult).toList());
        };
    }

    private static BetaContentBlockParam toolResult(AiToolResult result) {
        return BetaContentBlockParam.ofToolResult(BetaToolResultBlockParam.builder()
                .toolUseId(result.toolCallId())
                .content(result.content())
                .isError(result.error())
                .build());
    }

    /** Strict, closed schema: the arguments the model writes are guaranteed to match it. */
    @SuppressWarnings("unchecked")
    static BetaTool tool(AiToolDefinition definition) {
        Map<String, Object> schema = definition.inputSchema();
        BetaTool.InputSchema.Properties.Builder properties = BetaTool.InputSchema.Properties.builder();
        Object declared = schema.get("properties");
        if (declared instanceof Map<?, ?> map) {
            ((Map<String, Object>) map).forEach((name, property) ->
                    properties.putAdditionalProperty(name, JsonValue.from(property)));
        }
        BetaTool.InputSchema.Builder input = BetaTool.InputSchema.builder()
                .properties(properties.build())
                .putAdditionalProperty("additionalProperties", JsonValue.from(false));
        if (schema.get("required") instanceof List<?> required) {
            input.required(required.stream().map(String::valueOf).toList());
        }
        return BetaTool.builder()
                .name(definition.name())
                .description(definition.description())
                .inputSchema(input.build())
                .strict(true)
                .build();
    }

    /** Stop reason first, content second. */
    static AiResult interpret(BetaMessage message, String configuredModel) {
        BetaUsage usage = message.usage();
        long in = usage == null ? 0 : usage.inputTokens();
        long out = usage == null ? 0 : usage.outputTokens();
        String model = Optional.ofNullable(message.model()).map(Object::toString).orElse(configuredModel);

        Optional<BetaStopReason> stop = message.stopReason();
        if (stop.isPresent()) {
            BetaStopReason reason = stop.get();
            if (BetaStopReason.REFUSAL.equals(reason)) {
                return AiResult.notOk(AiOutcome.REFUSED, model, in, out, "refusal");
            }
            if (BetaStopReason.MAX_TOKENS.equals(reason) || BetaStopReason.MODEL_CONTEXT_WINDOW_EXCEEDED.equals(reason)) {
                return AiResult.notOk(AiOutcome.TRUNCATED, model, in, out, reason.asString());
            }
            if (!BetaStopReason.END_TURN.equals(reason) && !BetaStopReason.STOP_SEQUENCE.equals(reason)) {
                return AiResult.notOk(AiOutcome.FAILED, model, in, out, "unexpected stop: " + reason.asString());
            }
        }
        String text = message.content().stream()
                .map(BetaContentBlock::text)
                .flatMap(Optional::stream)
                .map(BetaTextBlock::text)
                .collect(Collectors.joining());
        if (text.isBlank()) {
            return AiResult.notOk(AiOutcome.FAILED, model, in, out, "empty answer");
        }
        return AiResult.ok(text, model, in, out);
    }

    private static List<BetaContentBlockParam> blocks(List<AiContent> content) {
        return content.stream().map(AnthropicAiAssistAdapter::block).toList();
    }

    private static BetaContentBlockParam block(AiContent content) {
        return switch (content) {
            case AiContent.Text text -> BetaContentBlockParam.ofText(text.text());
            case AiContent.Image image -> BetaContentBlockParam.ofImage(BetaBase64ImageSource.builder()
                    .mediaType(BetaBase64ImageSource.MediaType.of(image.mediaType()))
                    .data(image.base64Data())
                    .build());
            case AiContent.Pdf pdf -> {
                BetaRequestDocumentBlock.Builder document = BetaRequestDocumentBlock.builder()
                        .source(BetaBase64PdfSource.builder().data(pdf.base64Data()).build());
                if (pdf.title() != null && !pdf.title().isBlank()) {
                    document.title(pdf.title());
                }
                yield BetaContentBlockParam.ofDocument(document.build());
            }
        };
    }

    private static BetaOutputConfig.Effort effort(AiEffort effort) {
        return switch (effort) {
            case LOW -> BetaOutputConfig.Effort.LOW;
            case MEDIUM -> BetaOutputConfig.Effort.MEDIUM;
            case HIGH -> BetaOutputConfig.Effort.HIGH;
            case XHIGH -> BetaOutputConfig.Effort.XHIGH;
            case MAX -> BetaOutputConfig.Effort.MAX;
        };
    }

    private static BetaJsonOutputFormat.Schema schema(Map<String, Object> schema) {
        BetaJsonOutputFormat.Schema.Builder builder = BetaJsonOutputFormat.Schema.builder();
        schema.forEach((key, value) -> builder.putAdditionalProperty(key, JsonValue.from(value)));
        return builder.build();
    }
}
