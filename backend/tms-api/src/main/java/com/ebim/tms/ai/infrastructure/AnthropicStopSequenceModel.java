package com.ebim.tms.ai.infrastructure;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.PermissionDeniedException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.UnauthorizedException;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.StructuredMessage;
import com.anthropic.models.messages.StructuredMessageCreateParams;
import com.anthropic.models.messages.StructuredOutputConfig;
import com.anthropic.models.messages.StructuredTextBlock;
import com.anthropic.models.messages.Usage;
import com.ebim.tms.ai.application.port.StopSequenceModelPort;
import com.ebim.tms.shared.reference.StopSequenceAdvisorPort.AdviceFailedException;
import com.ebim.tms.shared.reference.StopSequenceAdvisorPort.AdviceFailedException.Reason;
import com.ebim.tms.shared.reference.StopSequenceAdvisorPort.StopSequenceAdvice;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import jakarta.annotation.PreDestroy;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * {@link StopSequenceModelPort} over Claude: one call with structured output (ADR-030). The prompt
 * and the rules are the application's ({@code ai.application.StopSequenceAdvisorService},
 * {@code ai.domain.StopSequencePrompt}); this class only carries them to the Anthropic API and
 * translates the answer and every failure into the port's plain values, reporting the tokens each
 * call cost.
 *
 * <h2>Refusals</h2>
 *
 * The request opts into server-side fallbacks ({@code fallbacks: "default"}): if a safety
 * classifier declines it, the API retries on a model it picks for that category. A question made of
 * numbers should never be declined; this is insurance, and a refusal that still comes back is
 * reported as {@code ai-unavailable} like any other unusable answer.
 */
@Component
@EnableConfigurationProperties(AnthropicProperties.class)
public class AnthropicStopSequenceModel implements StopSequenceModelPort {

    private static final Logger log = LoggerFactory.getLogger(AnthropicStopSequenceModel.class);

    static final String FALLBACK_BETA = "server-side-fallback-2026-07-01";

    private final AnthropicProperties properties;
    private volatile AnthropicClient client;

    public AnthropicStopSequenceModel(AnthropicProperties properties) {
        this.properties = properties;
    }

    /** What the model must return. Each field's description becomes part of the JSON schema it is held to. */
    public record SequenceAnswer(
            @JsonPropertyDescription("Every stop number exactly once, in the proposed visiting order.")
            List<Integer> sequence,
            @JsonPropertyDescription("Why this order, in Spanish, in at most three short sentences.")
            String rationale) {
    }

    @Override
    public boolean configured() {
        return properties.configured();
    }

    @Override
    public StopSequenceAdvice propose(String systemPrompt, String userMessage) {
        if (!configured()) {
            // The application asks configured() first; this keeps an HTTP client from ever being
            // built without a key if a caller forgets.
            throw new IllegalStateException("No Anthropic API key is configured (tms.ai.anthropic.api-key).");
        }
        StructuredMessageCreateParams<SequenceAnswer> params = MessageCreateParams.builder()
                .model(properties.model())
                .maxTokens(properties.maxTokens())
                .system(systemPrompt)
                .outputConfig(StructuredOutputConfig.<SequenceAnswer>builder()
                        .effort(OutputConfig.Effort.of(properties.effort()))
                        .format(SequenceAnswer.class)
                        .build())
                .addUserMessage(userMessage)
                .putAdditionalHeader("anthropic-beta", FALLBACK_BETA)
                .putAdditionalBodyProperty("fallbacks", JsonValue.from("default"))
                .build();

        StructuredMessage<SequenceAnswer> response;
        try {
            response = client().messages().create(params);
        } catch (RateLimitException failure) {
            throw unspent("Anthropic rate limit reached.", failure);
        } catch (UnauthorizedException | PermissionDeniedException failure) {
            log.error("Anthropic rejected the configured API key (HTTP {}); check tms.ai.anthropic.api-key",
                    failure.statusCode());
            throw unspent("Anthropic rejected the configured API key.", failure);
        } catch (AnthropicServiceException failure) {
            log.warn("Anthropic answered HTTP {} to a stop-sequence request", failure.statusCode());
            throw unspent("Anthropic answered HTTP " + failure.statusCode() + ".", failure);
        } catch (AnthropicException failure) {
            // Network, timeout, or an answer that did not parse against the schema.
            log.warn("Stop-sequence request to Anthropic failed: {}", failure.getClass().getSimpleName());
            throw unspent("Anthropic could not be reached or gave an unreadable answer.", failure);
        }

        // From here on the provider answered, so the call cost what its usage says - answer or not.
        String model = response.model().asString();
        Usage usage = response.usage();
        long in = usage == null ? 0 : usage.inputTokens();
        long out = usage == null ? 0 : usage.outputTokens();
        StopReason stopReason = response.stopReason().orElse(null);
        if (StopReason.REFUSAL.equals(stopReason)) {
            throw new AdviceFailedException(Reason.REFUSED, "The model declined the request.", model, in, out, null);
        }
        if (StopReason.MAX_TOKENS.equals(stopReason)) {
            throw new AdviceFailedException(Reason.CUT_OFF,
                    "The model ran out of tokens before answering; raise tms.ai.anthropic.max-tokens.", model, in, out,
                    null);
        }
        SequenceAnswer answer;
        try {
            answer = response.content().stream()
                    .flatMap(block -> block.text().stream())
                    .map(StructuredTextBlock::text)
                    .findFirst()
                    .orElseThrow(() -> new AdviceFailedException(Reason.FAILED, "The model gave no answer.", model,
                            in, out, null));
        } catch (AnthropicException failure) {
            throw new AdviceFailedException(Reason.FAILED, "The model's answer did not match the schema.", model, in,
                    out, failure);
        }
        return new StopSequenceAdvice(answer.sequence(), answer.rationale(), model, in, out);
    }

    /** A failure before the provider answered: nothing reported, so nothing to meter but the attempt. */
    private AdviceFailedException unspent(String message, Throwable cause) {
        return new AdviceFailedException(Reason.FAILED, message, properties.model(), 0, 0, cause);
    }

    /** Built on first use, so a deployment without a key never constructs an HTTP client at all. */
    private AnthropicClient client() {
        AnthropicClient current = client;
        if (current == null) {
            synchronized (this) {
                current = client;
                if (current == null) {
                    current = AnthropicOkHttpClient.builder()
                            .apiKey(properties.apiKey())
                            .timeout(properties.timeout())
                            .maxRetries(properties.maxRetries())
                            .build();
                    client = current;
                }
            }
        }
        return current;
    }

    @PreDestroy
    void close() {
        AnthropicClient current = client;
        if (current != null) {
            current.close();
        }
    }
}
