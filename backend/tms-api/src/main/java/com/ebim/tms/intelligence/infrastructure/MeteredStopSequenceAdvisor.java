package com.ebim.tms.intelligence.infrastructure;

import com.ebim.tms.intelligence.application.AiAssistant;
import com.ebim.tms.intelligence.application.AiAvailability;
import com.ebim.tms.intelligence.application.AiFeatures;
import com.ebim.tms.intelligence.application.AiOutcome;
import com.ebim.tms.intelligence.application.AiTextGuard;
import com.ebim.tms.shared.api.FeatureNotConfiguredException;
import com.ebim.tms.shared.reference.StopSequenceAdvisorPort;
import com.ebim.tms.shared.security.CompanyScope;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * ADR-030's route assistant behind ADR-035's gates (ADR-035, "Relation to ADR-030"). The
 * {@link StopSequenceAdvisorPort} every caller receives: it lets a call through only when the
 * installation switch ({@code tms.ai.enabled}), the provider key and the company's own switch
 * ({@code company_settings.ai_enabled}) are all on and the company still has daily budget; it then
 * asks the ADR-030 provider ({@link StopSequenceAdvisorPort#PROVIDER_BEAN}) and writes one
 * {@code tms.ai_usage} row ({@link AiFeatures#ROUTE_STOP_SEQUENCE}) with the tokens the provider
 * reported.
 *
 * <p>What the caller sees is otherwise unchanged: {@code 503 feature-not-configured} when a switch
 * is off or there is no key (the detail says which), {@code 429 rate-limited} when the budget is
 * spent, and the provider's own answer or {@code 502 ai-unavailable}. An answer that does not name
 * every stop exactly once is returned as it came - the caller refuses it - but metered as
 * {@code FAILED}: those tokens bought nothing.
 *
 * <p>Lives here, not in {@code com.ebim.tms.ai}, because no business module may depend on
 * {@code intelligence} ({@code ModuleBoundaryTest}); here it depends on {@code shared} alone.
 */
@Component
@Primary
public class MeteredStopSequenceAdvisor implements StopSequenceAdvisorPort {

    static final int MAX_RATIONALE_CHARS = 600;

    private final AiAssistant assistant;
    private final StopSequenceAdvisorPort provider;

    public MeteredStopSequenceAdvisor(AiAssistant assistant,
            @Qualifier(StopSequenceAdvisorPort.PROVIDER_BEAN) StopSequenceAdvisorPort provider) {
        this.assistant = assistant;
        this.provider = provider;
    }

    @Override
    public void requireAvailable(CompanyScope scope) {
        AiAvailability availability = assistant.availability(scope, AiFeatures.ROUTE_STOP_SEQUENCE);
        switch (availability) {
            case INSTALLATION_DISABLED -> throw new FeatureNotConfiguredException(
                    "AI assistance is switched off for this installation (tms.ai.enabled).");
            case NOT_CONFIGURED -> throw new FeatureNotConfiguredException(
                    "The AI assistant is not configured: set tms.ai.anthropic.api-key (ANTHROPIC_API_KEY).");
            case FEATURE_DISABLED -> throw new FeatureNotConfiguredException(
                    "The route assistant is switched off by the operator (tms.ai.features.route-stop-sequence.enabled).");
            case COMPANY_DISABLED -> throw new FeatureNotConfiguredException(
                    "AI assistance is switched off for this company; an administrator can turn it on in the "
                            + "company settings.");
            case ENABLED -> provider.requireAvailable(scope);
        }
    }

    @Override
    public StopSequenceAdvice advise(CompanyScope scope, StopSequenceQuestion question) {
        requireAvailable(scope);
        assistant.requireBudget(scope, AiFeatures.ROUTE_STOP_SEQUENCE);

        long started = System.nanoTime();
        StopSequenceAdvice advice;
        try {
            advice = provider.advise(scope, question);
        } catch (AdviceFailedException failed) {
            meter(scope, failed.model(), failed.inputTokens(), failed.outputTokens(),
                    AiOutcome.valueOf(failed.reason().name()), started);
            throw failed;
        } catch (FeatureNotConfiguredException notConfigured) {
            // No call was made: nothing to meter.
            throw notConfigured;
        } catch (RuntimeException unexpected) {
            meter(scope, null, 0, 0, AiOutcome.FAILED, started);
            throw unexpected;
        }
        AiOutcome outcome = StopSequenceAdvisorPort.namesEveryStopOnce(advice.sequence(), question.stops().size())
                ? AiOutcome.OK : AiOutcome.FAILED;
        meter(scope, advice.model(), advice.inputTokens(), advice.outputTokens(), outcome, started);
        // The rationale is shown to the dispatcher: no link or markup survives (ADR-035 addendum).
        return new StopSequenceAdvice(advice.sequence(), AiTextGuard.clean(advice.rationale(), MAX_RATIONALE_CHARS),
                advice.model(), advice.inputTokens(), advice.outputTokens());
    }

    private void meter(CompanyScope scope, String model, long in, long out, AiOutcome outcome, long started) {
        int durationMs = (int) Math.min(Integer.MAX_VALUE, (System.nanoTime() - started) / 1_000_000);
        assistant.recordCall(scope, AiFeatures.ROUTE_STOP_SEQUENCE, model, in, out, outcome, durationMs);
    }
}
