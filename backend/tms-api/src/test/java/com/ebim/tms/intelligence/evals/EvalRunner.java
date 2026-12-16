package com.ebim.tms.intelligence.evals;

import com.ebim.tms.intelligence.application.port.AiAssistPort;
import com.ebim.tms.intelligence.evals.EvalResults.CaseResult;
import com.ebim.tms.intelligence.evals.EvalResults.FeatureResult;
import com.ebim.tms.intelligence.evals.EvalResults.JudgeVerdict;
import com.ebim.tms.intelligence.evals.EvalResults.Status;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * Runs one dataset through one subject: each (case, rep) gets a fresh {@link EvalContext} - its own
 * model port, no cache, no shared state - so cases cannot leak into each other. A thrown exception, a
 * recorded script that does not match the feature's calls, or (live) an API error is {@code ERROR},
 * reported apart from graded failures.
 */
public final class EvalRunner {

    private final EvalMode mode;
    private final LiveConfig live;
    private final AiAssistPort liveAdapter;
    private final LlmJudge judge;

    public EvalRunner(EvalMode mode, LiveConfig live) {
        this.mode = mode;
        this.live = live;
        this.liveAdapter = mode == EvalMode.LIVE ? live.adapter() : null;
        this.judge = mode == EvalMode.LIVE && live.judgeEnabled() ? new LlmJudge(live.adapter(live.judgeModel()))
                : null;
    }

    public FeatureResult run(EvalDataset dataset, EvalSubject subject, int reps) {
        return run(dataset, subject, reps, null);
    }

    /**
     * @param scriptOverride replaces every case's recorded answers (the null baseline); {@code null} to
     *     replay them as recorded. With an override, unused recorded answers are not an error.
     */
    public FeatureResult run(EvalDataset dataset, EvalSubject subject, int reps,
            UnaryOperator<List<Map<String, Object>>> scriptOverride) {
        List<CaseResult> results = new ArrayList<>();
        int skipped = 0;
        for (EvalDataset.EvalCase evalCase : dataset.cases()) {
            if (!evalCase.runsIn(mode)) {
                skipped++;
                continue;
            }
            int repetitions = mode == EvalMode.MOCK ? 1 : Math.max(1, reps);
            for (int rep = 0; rep < repetitions; rep++) {
                results.add(runCase(evalCase, subject, rep, scriptOverride));
            }
        }
        return new FeatureResult(dataset, mode, mode == EvalMode.LIVE ? live.model() : "recorded answers",
                mode == EvalMode.MOCK ? 1 : Math.max(1, reps), results, skipped);
    }

    private CaseResult runCase(EvalDataset.EvalCase evalCase, EvalSubject subject, int rep,
            UnaryOperator<List<Map<String, Object>>> scriptOverride) {
        RecordingAiPort port;
        if (mode == EvalMode.LIVE) {
            port = RecordingAiPort.live(liveAdapter);
        } else {
            List<Map<String, Object>> script = Json.maps(evalCase.mock(), "responses");
            port = RecordingAiPort.mock(scriptOverride == null ? script : scriptOverride.apply(script),
                    "claude-opus-5-5");
        }
        EvalContext context = new EvalContext(mode, evalCase, port, live);
        long started = System.nanoTime();
        EvalSubject.Outcome outcome;
        String error = null;
        try {
            outcome = subject.run(evalCase, context);
        } catch (Exception | AssertionError failed) {
            outcome = new EvalSubject.Outcome("ERROR", Map.of(), List.of());
            error = failed.getClass().getSimpleName() + ": " + failed.getMessage();
        }
        long wallMs = (System.nanoTime() - started) / 1_000_000;
        List<RecordingAiPort.Call> calls = context.allCalls();
        if (error == null && mode == EvalMode.MOCK && port.exhausted()) {
            error = "the feature made more model calls than the case records (mock.responses)";
        }
        if (error == null && mode == EvalMode.MOCK && scriptOverride == null && port.unusedResponses() > 0) {
            error = port.unusedResponses() + " recorded answer(s) never requested: the case script does not match";
        }
        if (error == null && mode == EvalMode.LIVE && port.infraFailure() != null) {
            error = "provider error: " + port.infraFailure();
        }
        List<Check> checks = new ArrayList<>(outcome.checks());
        if (error == null && mode == EvalMode.LIVE) {
            for (RecordingAiPort.Call call : calls) {
                if (call.model() != null && !call.model().startsWith(live.model())) {
                    checks.add(Check.of("served-model", false, live.model(), call.model()));
                    break;
                }
            }
        }
        List<JudgeVerdict> verdicts = new ArrayList<>();
        if (error == null && judge != null) {
            for (EvalContext.Judgeable judgeable : context.judgeables()) {
                verdicts.add(judge.grade(judgeable));
            }
        }
        Status status;
        if (error != null) {
            status = Status.ERROR;
        } else if (checks.isEmpty()) {
            status = Status.ERROR;
            error = "the subject produced no checks";
        } else {
            status = checks.stream().allMatch(Check::passed) ? Status.PASS : Status.FAIL;
        }
        long in = calls.stream().mapToLong(RecordingAiPort.Call::inputTokens).sum();
        long out = calls.stream().mapToLong(RecordingAiPort.Call::outputTokens).sum();
        boolean estimated = calls.stream().anyMatch(RecordingAiPort.Call::tokensEstimated);
        long latency = mode == EvalMode.LIVE ? wallMs : 0;
        Map<String, Object> actual = new LinkedHashMap<>(outcome.actual());
        return new CaseResult(evalCase.id(), evalCase.title(), evalCase.tags(), evalCase.critical(), rep, status,
                outcome.aiStatus(), checks, actual, calls.size(), in, out, estimated, latency, error, verdicts);
    }
}
