package com.ebim.tms.ai.application;

import com.ebim.tms.ai.application.port.StopSequenceModelPort;
import com.ebim.tms.ai.domain.StopSequencePrompt;
import com.ebim.tms.shared.api.FeatureNotConfiguredException;
import com.ebim.tms.shared.reference.StopSequenceAdvisorPort;
import com.ebim.tms.shared.security.CompanyScope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * The provider of {@link StopSequenceAdvisorPort} (ADR-030), registered as
 * {@link StopSequenceAdvisorPort#PROVIDER_BEAN}. Callers receive it through
 * {@code intelligence.infrastructure.MeteredStopSequenceAdvisor}, which adds the AI switches, the
 * daily budget and the usage ledger (ADR-035). This class knows nothing of companies: it builds the
 * question from {@link StopSequencePrompt} and asks whatever model sits behind
 * {@link StopSequenceModelPort}.
 *
 * <h2>Why one call and not an agent loop</h2>
 *
 * The whole problem fits in one message - a dozen or two points and their distance matrix - and
 * the answer is one permutation. A tool loop would add turns, latency and cost to reach the same
 * place. The caller then measures the proposal against the current order with the same matrix, so
 * a weak answer is visible as one.
 *
 * <h2>Why the matrix and not just the coordinates</h2>
 *
 * The matrix is what {@code RoutingPort} would charge the trip with - road estimates, possibly
 * asymmetric. Coordinates alone would invite the model to optimise straight lines, and the totals
 * the planner sees would then disagree with the distances the rest of TMS uses.
 */
@Service(StopSequenceAdvisorPort.PROVIDER_BEAN)
public class StopSequenceAdvisorService implements StopSequenceAdvisorPort {

    private static final Logger log = LoggerFactory.getLogger(StopSequenceAdvisorService.class);

    private final StopSequenceModelPort model;

    public StopSequenceAdvisorService(StopSequenceModelPort model) {
        this.model = model;
    }

    /** Only the key: the company is the metering decorator's business. */
    @Override
    public void requireAvailable(CompanyScope scope) {
        if (!model.configured()) {
            throw new FeatureNotConfiguredException(
                    "The AI assistant is not configured: set tms.ai.anthropic.api-key (ANTHROPIC_API_KEY).");
        }
    }

    @Override
    public StopSequenceAdvice advise(CompanyScope scope, StopSequenceQuestion question) {
        requireAvailable(scope);
        long started = System.nanoTime();
        StopSequenceAdvice advice =
                model.propose(StopSequencePrompt.SYSTEM_PROMPT, StopSequencePrompt.userMessage(question));
        log.info("Stop sequence proposed by {} for {} stops in {} ms", advice.model(), question.stops().size(),
                (System.nanoTime() - started) / 1_000_000);
        return advice;
    }
}
