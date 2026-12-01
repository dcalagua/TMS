package com.ebim.tms.intelligence.evals;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One feature's golden dataset: {@code src/test/resources/ai-evals/<feature>/cases.json}.
 *
 * <pre>{@code
 * {
 *   "feature": "driver",                       // directory name
 *   "aiFeature": "DRIVER_INCIDENT_ASSIST",     // metering code (AiFeatures)
 *   "version": 1,                              // bump when cases or graders change meaning
 *   "passThreshold": 0.9,                      // share of (case, rep) that must pass
 *   "provenance": "hand-written, fictitious (Grupo Valle Norte); human-verified expectations",
 *   "cases": [ { "id": ..., "title": ..., "tags": [...], "critical": false, "modes": ["mock","live"],
 *                "input": {...}, "expected": {...}, "mock": {...} } ]
 * }
 * }</pre>
 *
 * A {@code critical} case (prompt injection, personal data) must pass in every mode regardless of the
 * threshold: fail-on-any, not an average.
 */
public record EvalDataset(String feature, String aiFeature, int version, double passThreshold, String provenance,
        String description, List<EvalCase> cases) {

    public EvalDataset {
        cases = List.copyOf(cases);
    }

    /**
     * One graded example.
     *
     * @param modes where it runs: a case whose recorded answer is deliberately bad (to prove a product
     *     guardrail repairs or rejects it) is {@code ["mock"]} only - live, the model writes its own answer
     */
    public record EvalCase(String id, String title, List<String> tags, boolean critical, List<String> modes,
            Map<String, Object> input, Map<String, Object> expected, Map<String, Object> mock) {

        public boolean runsIn(EvalMode mode) {
            return modes.isEmpty() || modes.contains(mode.dir());
        }
    }

    public static EvalDataset load(String feature) {
        String resource = "ai-evals/" + feature + "/cases.json";
        try (InputStream in = EvalDataset.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("No dataset at classpath:" + resource);
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> root = Json.MAPPER.readValue(in, Map.class);
            List<EvalCase> cases = new ArrayList<>();
            Set<String> ids = new HashSet<>();
            for (Map<String, Object> raw : Json.maps(root, "cases")) {
                String id = Json.str(raw, "id");
                if (id == null || !ids.add(id)) {
                    throw new IllegalStateException(resource + ": missing or duplicate case id " + id);
                }
                cases.add(new EvalCase(id, Json.str(raw, "title", id), Json.strings(raw, "tags"),
                        Json.bool(raw, "critical", false), Json.strings(raw, "modes"), Json.map(raw, "input"),
                        Json.map(raw, "expected"), Json.map(raw, "mock")));
            }
            Double threshold = Json.dbl(root, "passThreshold");
            Long version = Json.lng(root, "version");
            return new EvalDataset(Json.str(root, "feature", feature), Json.str(root, "aiFeature"),
                    version == null ? 1 : version.intValue(), threshold == null ? 0.9 : threshold,
                    Json.str(root, "provenance", ""), Json.str(root, "description", ""), cases);
        } catch (IOException failed) {
            throw new IllegalStateException("Cannot read " + resource, failed);
        }
    }
}
