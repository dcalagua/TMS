package com.ebim.tms.intelligence.evals;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.intelligence.application.addresses.AddressNormalizerEvalSubject;
import com.ebim.tms.intelligence.application.ask.AskTmsEvalSubject;
import com.ebim.tms.intelligence.application.copilot.BriefingEvalSubject;
import com.ebim.tms.intelligence.application.documents.DocumentReaderEvalSubject;
import com.ebim.tms.intelligence.application.driver.DriverProblemEvalSubject;
import com.ebim.tms.intelligence.application.intake.OrderIntakeEvalSubject;
import com.ebim.tms.intelligence.application.settlement.DiscrepancyEvalSubject;
import com.ebim.tms.intelligence.application.smartimport.SmartImportMappingEvalSubject;
import com.ebim.tms.intelligence.evals.EvalResults.FeatureResult;
import com.ebim.tms.intelligence.infrastructure.RouteStopEvalSubject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestFactory;

/**
 * The AI eval suite (docs/ai/EVALS.md). Tagged {@code ai-eval} and excluded from the default build
 * (surefire {@code excludedGroups}); run it with {@code scripts/ai-evals/run.sh} (mock, offline) or
 * {@code scripts/ai-evals/run.sh --live} (real API, after a cost estimate and a confirmation).
 *
 * <p>Per feature: run every case through the feature's real entry point, write the report, and fail
 * the test when the feature's gate fails. Then, mock only, the <b>null baseline</b>: the same cases with
 * every recorded answer replaced by an empty one must fall below the threshold - otherwise the graders
 * are too lenient to mean anything.
 *
 * <p>System properties: {@code tms.ai.evals.mode} (mock | live), {@code tms.ai.evals.features}
 * (comma-separated subset), {@code tms.ai.evals.reps} (live), {@code tms.ai.evals.out} (report root),
 * {@code tms.ai.evals.judge} (live LLM judge, informative).
 */
@Tag("ai-eval")
class AiEvalSuite {

    static {
        // The document cases render synthetic pages with Java2D.
        System.setProperty("java.awt.headless", "true");
    }

    static final List<EvalSubject> SUBJECTS = List.of(
            new OrderIntakeEvalSubject(),
            new DriverProblemEvalSubject(),
            new AddressNormalizerEvalSubject(),
            new DocumentReaderEvalSubject(),
            new SmartImportMappingEvalSubject(),
            new AskTmsEvalSubject(),
            new BriefingEvalSubject(),
            new DiscrepancyEvalSubject(),
            new RouteStopEvalSubject());

    @TestFactory
    Stream<DynamicTest> evals() {
        EvalMode mode = EvalMode.fromSystemProperties();
        LiveConfig live = mode == EvalMode.LIVE ? LiveConfig.require() : null;
        EvalRunner runner = new EvalRunner(mode, live);
        EvalReportWriter writer = new EvalReportWriter(mode);
        int reps = Integer.getInteger("tms.ai.evals.reps", 1);
        List<FeatureResult> results = new ArrayList<>();
        List<DynamicTest> tests = new ArrayList<>();
        for (EvalSubject subject : selected()) {
            tests.add(DynamicTest.dynamicTest(subject.feature(), () -> {
                EvalDataset dataset = EvalDataset.load(subject.feature());
                FeatureResult result = runner.run(dataset, subject, reps);
                results.add(result);
                writer.writeFeature(result);
                assertThat(result.gatePassed())
                        .as("%s: %d/%d passed (threshold %.0f %%), critical failures %s, errors %d - see %s",
                                subject.feature(), result.passed(), result.graded(),
                                dataset.passThreshold() * 100, result.criticalFailures().stream()
                                        .map(EvalResults.CaseResult::caseId).toList(), result.errors(),
                                writer.dir().resolve(subject.feature() + ".md"))
                        .isTrue();
            }));
        }
        tests.add(DynamicTest.dynamicTest("report", () -> {
            String costModel = mode == EvalMode.LIVE ? live.model() : "claude-opus-5-5";
            writer.writeIndex(results, costModel);
            if (mode == EvalMode.MOCK) {
                long in = results.stream().mapToLong(FeatureResult::inputTokens).sum();
                long out = results.stream().mapToLong(FeatureResult::outputTokens).sum();
                writeEstimate(EvalReportWriter.estimateText(results, System.getProperty("tms.ai.evals.model",
                        "claude-opus-5-5"), in, out));
            }
        }));
        return tests.stream();
    }

    /** Mock only: graders that pass an empty answer are not grading. */
    @TestFactory
    Stream<DynamicTest> nullBaseline() {
        if (EvalMode.fromSystemProperties() != EvalMode.MOCK) {
            return Stream.empty();
        }
        EvalRunner runner = new EvalRunner(EvalMode.MOCK, null);
        List<FeatureResult> nulls = new ArrayList<>();
        List<DynamicTest> tests = new ArrayList<>(selected().stream().map(subject -> DynamicTest.dynamicTest(
                subject.feature() + " null baseline", () -> {
                    EvalDataset dataset = EvalDataset.load(subject.feature());
                    FeatureResult nulled = runner.run(dataset, subject, 1, script -> script.stream()
                            .map(AiEvalSuite::nullAnswer).toList());
                    nulls.add(nulled);
                    assertThat(nulled.passRate())
                            .as("%s: an empty model answer still passes %d/%d cases - the graders are too lenient",
                                    subject.feature(), nulled.passed(), nulled.graded())
                            .isLessThan(Math.min(dataset.passThreshold(), 0.5));
                })).toList());
        tests.add(DynamicTest.dynamicTest("null baseline report", () -> {
            StringBuilder md = new StringBuilder("# AI evals - null baseline (mock)\n\n> Generated by "
                    + "`scripts/ai-evals/run.sh`. Every recorded answer replaced by an empty one (`{}`, or \"No tengo "
                    + "esa información.\" for a conversation turn): the graders must fail it. A case that still "
                    + "passes expects a fallback status (REFUSED, FAILED...) and grades only that.\n\n"
                    + "| Feature | Passed with empty answers | Rate | Must stay below |\n|---|---|---|---|\n");
            for (FeatureResult nulled : nulls) {
                md.append("| ").append(nulled.dataset().feature()).append(" | ").append(nulled.passed()).append('/')
                        .append(nulled.graded()).append(" | ").append(EvalReportWriter.pct(nulled.passRate()))
                        .append(" | ").append(EvalReportWriter.pct(Math.min(nulled.dataset().passThreshold(), 0.5)))
                        .append(" |\n");
            }
            Path target = new EvalReportWriter(EvalMode.MOCK).dir().resolve("null-baseline.md");
            Files.createDirectories(target.getParent());
            Files.writeString(target, md.toString());
        }));
        return tests.stream();
    }

    /** The same kind of answer, empty: "{}" for a structured call, a shrug for a conversation turn. */
    private static Map<String, Object> nullAnswer(Map<String, Object> recorded) {
        if (Json.has(recorded, "toolCalls") || Json.has(recorded, "answer")) {
            return Map.of("answer", "No tengo esa información.");
        }
        if (Json.has(recorded, "advice")) {
            return Map.of("advice", Map.of("sequence", List.of(), "rationale", ""));
        }
        return Map.of("text", "{}");
    }

    private static List<EvalSubject> selected() {
        String only = System.getProperty("tms.ai.evals.features", "").strip();
        if (only.isEmpty()) {
            return SUBJECTS;
        }
        Set<String> wanted = Arrays.stream(only.split(",")).map(String::strip).collect(Collectors.toSet());
        return SUBJECTS.stream().filter(subject -> wanted.contains(subject.feature())).toList();
    }

    private static void writeEstimate(String text) throws IOException {
        Path target = Path.of("target", "ai-evals", "live-estimate.txt");
        Files.createDirectories(target.getParent());
        Files.writeString(target, text.replace("**", "") + "\n");
    }
}
