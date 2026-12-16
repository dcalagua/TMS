package com.ebim.tms.intelligence.evals;

import com.ebim.tms.ai.application.StopSequenceAdvisorService;
import com.ebim.tms.ai.infrastructure.AnthropicProperties;
import com.ebim.tms.ai.infrastructure.AnthropicStopSequenceModel;
import com.ebim.tms.intelligence.application.AiProperties;
import com.ebim.tms.intelligence.application.port.AiAssistPort;
import com.ebim.tms.intelligence.infrastructure.AnthropicAiAssistAdapter;
import com.ebim.tms.intelligence.infrastructure.AnthropicClientFactory;
import com.ebim.tms.shared.reference.StopSequenceAdvisorPort;
import java.time.Duration;

/**
 * Live mode's settings and its three locks. A live run spends money on a real API, so it needs all of:
 * <ol>
 *   <li>{@code -Dtms.ai.evals.mode=live};</li>
 *   <li>{@code -Dtms.ai.evals.live-confirmed=true} - set by {@code scripts/ai-evals/run.sh --live} only
 *       after it printed the cost estimate and the operator agreed;</li>
 *   <li>a key in {@code ANTHROPIC_API_KEY} (or {@code TMS_AI_ANTHROPIC_API_KEY}) - read from the
 *       environment, never printed, never written to a report;</li>
 * </ol>
 * and, in CI ({@code CI} set), {@code -Dtms.ai.evals.allow-ci=true} as well.
 *
 * <p>The adapters are the production ones ({@link AnthropicAiAssistAdapter}, {@link
 * AnthropicStopSequenceModel} behind {@link StopSequenceAdvisorService}) with production settings:
 * what is measured is what ships.
 */
public final class LiveConfig {

    private final String apiKey;
    private final String model;
    private final String judgeModel;
    private final boolean judge;

    private LiveConfig(String apiKey, String model, String judgeModel, boolean judge) {
        this.apiKey = apiKey;
        this.model = model;
        this.judgeModel = judgeModel;
        this.judge = judge;
    }

    /** Throws, with the reason, unless every lock is open. Makes no call. */
    public static LiveConfig require() {
        if (!Boolean.getBoolean("tms.ai.evals.live-confirmed")) {
            throw new IllegalStateException("Live AI evals spend money: run them through "
                    + "scripts/ai-evals/run.sh --live, which prints the cost estimate and asks first "
                    + "(it sets -Dtms.ai.evals.live-confirmed=true).");
        }
        if (System.getenv("CI") != null && !Boolean.getBoolean("tms.ai.evals.allow-ci")) {
            throw new IllegalStateException("Live AI evals do not run in CI unless -Dtms.ai.evals.allow-ci=true.");
        }
        String key = firstNonBlank(System.getenv("ANTHROPIC_API_KEY"), System.getenv("TMS_AI_ANTHROPIC_API_KEY"));
        if (key == null) {
            throw new IllegalStateException("Live AI evals need ANTHROPIC_API_KEY (or TMS_AI_ANTHROPIC_API_KEY) "
                    + "in the environment.");
        }
        return new LiveConfig(key, System.getProperty("tms.ai.evals.model", "claude-opus-5-5"),
                System.getProperty("tms.ai.evals.judge-model", "claude-sonnet-5-5"),
                Boolean.getBoolean("tms.ai.evals.judge"));
    }

    public String model() {
        return model;
    }

    public boolean judgeEnabled() {
        return judge;
    }

    /** The production adapter, production defaults ({@code tms.ai.*}) except the model under test. */
    public AiAssistPort adapter() {
        return adapter(model);
    }

    AiAssistPort adapter(String forModel) {
        AiProperties properties = new AiProperties(true, forModel, "low", 4000, 0, Duration.ZERO,
                Duration.ofSeconds(90), true, new AiProperties.Anthropic(apiKey));
        return new AnthropicAiAssistAdapter(properties, new AnthropicClientFactory());
    }

    /** ADR-030's provider, as the route master's «Optimizar paradas» calls it. */
    public StopSequenceAdvisorPort routeProvider() {
        return new StopSequenceAdvisorService(
                new AnthropicStopSequenceModel(new AnthropicProperties(apiKey, model, null, null, null, null)));
    }

    String judgeModel() {
        return judgeModel;
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.strip();
            }
        }
        return null;
    }

    @Override
    public String toString() {
        return "LiveConfig[model=" + model + ", judge=" + judge + ", apiKey=<set>]";
    }
}
