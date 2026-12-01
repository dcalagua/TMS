package com.ebim.tms.intelligence.evals;

import java.util.List;
import java.util.Map;

/**
 * One AI feature under evaluation. An implementation calls the feature's <b>real entry point</b> - the
 * same service the controller calls, with the same prompt, schema, parsing and validation - over an
 * {@code AiAssistant} whose model is {@link EvalContext#port()}, and grades what comes back. It never
 * re-implements the model call.
 *
 * <p>Implementations live in the feature's own test package (they may use its package-private parts)
 * and are listed in {@link AiEvalSuite#SUBJECTS}.
 */
public interface EvalSubject {

    /** The dataset directory under {@code ai-evals/}. */
    String feature();

    /** Runs one case and grades it. Throwing is a harness error (status ERROR), never a model failure. */
    Outcome run(EvalDataset.EvalCase evalCase, EvalContext context) throws Exception;

    /**
     * @param aiStatus the feature's own status ({@code GENERATED}, {@code FAILED}, ...)
     * @param actual a compact view of the answer, for the report
     */
    record Outcome(String aiStatus, Map<String, Object> actual, List<Check> checks) {

        public Outcome {
            checks = List.copyOf(checks);
        }
    }
}
