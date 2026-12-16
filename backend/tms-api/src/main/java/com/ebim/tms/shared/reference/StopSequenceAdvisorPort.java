package com.ebim.tms.shared.reference;

import com.ebim.tms.shared.api.ProblemType;
import com.ebim.tms.shared.api.ProblemTypedException;
import com.ebim.tms.shared.security.CompanyScope;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

/**
 * Proposes the order in which a vehicle visits a set of stops (ADR-030). The route master's
 * "Optimizar paradas" asks it; {@code ai.application.StopSequenceAdvisorService} answers it, through
 * a model behind {@code ai.application.port.StopSequenceModelPort}.
 *
 * <p><b>Advice, never a decision.</b> The answer is shown to a planner next to the order they
 * already have, with both distances, and nothing changes until they apply it and save the route.
 * The caller validates the answer - every stop exactly once - before showing it, because a model
 * can be wrong in ways a compiler cannot catch.
 *
 * <p><b>Only geometry crosses the boundary.</b> The question carries coordinates and distances,
 * never a location's name, code, address, customer or company: an external service learns where
 * some points are and nothing about whose they are (ADR-030 section 3).
 *
 * <p><b>Two implementations, one in front of the other</b> (ADR-035, "Relation to ADR-030"). The
 * provider - {@code ai.application.StopSequenceAdvisorService}, registered under
 * {@link #PROVIDER_BEAN} - asks the model. In front of it, and the one callers receive
 * ({@code @Primary}), {@code intelligence.infrastructure.MeteredStopSequenceAdvisor} applies the
 * installation switch, the company switch and the daily token budget, and writes one
 * {@code tms.ai_usage} row per call. The company travels in the {@link CompanyScope} for that.
 */
public interface StopSequenceAdvisorPort {

    /** The bean name of the provider the metering decorator delegates to. */
    String PROVIDER_BEAN = "stopSequenceProvider";

    /**
     * Refuses, before any work is done, when this company cannot be answered: no API key, AI
     * switched off for the installation, or switched off for the company.
     *
     * @throws com.ebim.tms.shared.api.FeatureNotConfiguredException naming which of those it is
     */
    void requireAvailable(CompanyScope scope);

    /**
     * The proposed visiting order, for the scope's company.
     *
     * @throws com.ebim.tms.shared.api.FeatureNotConfiguredException when {@link #requireAvailable} would
     * @throws com.ebim.tms.shared.api.ProblemTypedException {@code rate-limited} when the company has
     *     spent its daily AI token budget
     * @throws AdviceFailedException ({@code ai-unavailable}) when the provider failed, timed out or
     *     gave no usable answer
     */
    StopSequenceAdvice advise(CompanyScope scope, StopSequenceQuestion question);

    /**
     * Whether a sequence is usable: every stop number {@code 1..stops} exactly once. The caller
     * refuses anything else; the metering decorator uses it to record such an answer as failed.
     */
    static boolean namesEveryStopOnce(List<Integer> sequence, int stops) {
        return sequence.size() == stops
                && sequence.stream().allMatch(number -> number != null && number >= 1 && number <= stops)
                && new HashSet<>(sequence).size() == stops;
    }

    /**
     * Where the vehicle starts and the stops it must visit, in the order the planner has now.
     *
     * @param distanceKm a square matrix over the origin and the stops: index 0 is the origin and
     *     index {@code i} is {@code stops.get(i - 1)}; row is "from", column is "to". Road
     *     estimates, so it may be asymmetric. An entry is null where the leg could not be measured.
     */
    record StopSequenceQuestion(GeoPoint origin, List<GeoPoint> stops, List<List<BigDecimal>> distanceKm) {

        public StopSequenceQuestion {
            stops = List.copyOf(stops);
            // Copied by hand: List.copyOf refuses the null of an unmeasured leg.
            List<List<BigDecimal>> rows = new ArrayList<>(distanceKm.size());
            for (List<BigDecimal> row : distanceKm) {
                rows.add(Collections.unmodifiableList(new ArrayList<>(row)));
            }
            distanceKm = Collections.unmodifiableList(rows);
            if (rows.size() != stops.size() + 1 || rows.stream().anyMatch(row -> row.size() != rows.size())) {
                throw new IllegalArgumentException("the distance matrix must be square over the origin and every stop");
            }
        }
    }

    /**
     * @param sequence  the stops in the proposed visiting order, as 1-based positions in the
     *                  question's {@code stops} - unvalidated: the caller checks it is a permutation
     * @param rationale why this order, in Spanish, for the planner to read; may be blank
     * @param model     the model that answered, for the planner and the logs
     * @param inputTokens  input tokens the provider reported for the call, for metering
     * @param outputTokens output tokens (thinking included) the provider reported, for metering
     */
    record StopSequenceAdvice(List<Integer> sequence, String rationale, String model, long inputTokens,
            long outputTokens) {

        public StopSequenceAdvice {
            sequence = sequence == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(sequence));
            inputTokens = Math.max(0, inputTokens);
            outputTokens = Math.max(0, outputTokens);
        }
    }

    /**
     * The provider gave no usable answer: {@code 502 ai-unavailable}. Carries what the call cost, so
     * a refusal or a truncated answer - which spend tokens all the same - is metered at its price.
     */
    class AdviceFailedException extends ProblemTypedException {

        private static final long serialVersionUID = 1L;

        /** Why there is no answer; the names match {@code intelligence.domain.AiOutcome}. */
        public enum Reason {
            /** The model declined (stop_reason {@code refusal}). */
            REFUSED,
            /** The answer hit the output ceiling (stop_reason {@code max_tokens}). */
            CUT_OFF,
            /** The provider failed, timed out, or answered something unreadable. */
            FAILED
        }

        private final Reason reason;
        private final String model;
        private final long inputTokens;
        private final long outputTokens;

        public AdviceFailedException(Reason reason, String message, String model, long inputTokens,
                long outputTokens, Throwable cause) {
            super(ProblemType.AI_UNAVAILABLE, message, cause);
            this.reason = reason;
            this.model = model;
            this.inputTokens = Math.max(0, inputTokens);
            this.outputTokens = Math.max(0, outputTokens);
        }

        public Reason reason() {
            return reason;
        }

        public String model() {
            return model;
        }

        public long inputTokens() {
            return inputTokens;
        }

        public long outputTokens() {
            return outputTokens;
        }
    }
}
