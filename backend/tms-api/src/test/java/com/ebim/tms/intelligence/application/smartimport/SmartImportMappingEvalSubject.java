package com.ebim.tms.intelligence.application.smartimport;

import com.ebim.tms.intelligence.evals.Check;
import com.ebim.tms.intelligence.evals.EvalContext;
import com.ebim.tms.intelligence.evals.EvalDataset;
import com.ebim.tms.intelligence.evals.EvalSubject;
import com.ebim.tms.intelligence.evals.Graders;
import com.ebim.tms.intelligence.evals.Json;
import com.ebim.tms.shared.security.Permission;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * «Importación inteligente» under eval: a spreadsheet exported from another system (headers + a few
 * rows) through {@link AiMappingProposer#propose} - the call {@code SmartImportService.analyze} makes -
 * and then {@link MappingValidator#validate}, exactly as the service checks the proposal. Graded on the
 * <b>validated</b> mapping (field -> column, transform), on fields that must stay unmapped, and on what
 * was sent: no personal cell value may leave TMS unmasked - phones, e-mails, document numbers, names.
 *
 * <p>Input: {@code target}, {@code headers}, {@code rows}. Expected: {@code status}, {@code mapping}
 * {field: column}, {@code transforms} {field: transform}, {@code notMapped} [fields],
 * {@code sentMustNotContain} (on top of the automatic check of every maskable cell).
 */
public class SmartImportMappingEvalSubject implements EvalSubject {

    @Override
    public String feature() {
        return "smart-import";
    }

    @Override
    public Outcome run(EvalDataset.EvalCase evalCase, EvalContext context) {
        Map<String, Object> input = evalCase.input();
        Map<String, Object> expected = evalCase.expected();
        SmartImportTarget target = SmartImportTarget.valueOf(Json.str(input, "target"));
        List<List<String>> raw = new ArrayList<>();
        raw.add(Json.strings(input, "headers"));
        for (Object row : Json.list(input, "rows")) {
            List<String> cells = new ArrayList<>();
            for (Object cell : (List<?>) row) {
                cells.add(cell == null ? "" : String.valueOf(cell));
            }
            raw.add(cells);
        }
        SourceGrid grid = SourceGrid.of(raw, "eval-" + evalCase.id());
        List<ColumnProfile> profiles = ColumnProfile.of(grid);
        AiMappingProposer proposer = new AiMappingProposer(context.assistant(), context.mapper());

        AiMappingProposer.Proposal proposal = proposer.propose(context.scope(target.managePermission(),
                Permission.INTELLIGENCE_COPILOT_READ), target, profiles);
        MappingValidator.Check validated = MappingValidator.validate(target, grid.headers(), proposal.mapping());
        Map<String, ColumnMapping> byField = new LinkedHashMap<>();
        validated.mapping().forEach(line -> byField.putIfAbsent(line.field(), line));

        List<Check> checks = new ArrayList<>();
        String wantStatus = Json.str(expected, "status", "GENERATED");
        checks.add(Check.of("status", wantStatus.equals(proposal.status().name()), wantStatus, proposal.status()));
        if ("GENERATED".equals(wantStatus)) {
            Json.map(expected, "mapping").forEach((field, column) -> {
                ColumnMapping line = byField.get(field);
                checks.add(Graders.equalsNormalized("mapping:" + field, column, line == null ? null : line.column()));
            });
            Json.map(expected, "transforms").forEach((field, transform) -> {
                ColumnMapping line = byField.get(field);
                checks.add(Check.of("transform:" + field, line != null && String.valueOf(transform)
                        .equals(line.transform().name()), transform, line == null ? "unmapped" : line.transform()));
            });
            for (String field : Json.strings(expected, "notMapped")) {
                ColumnMapping line = byField.get(field);
                checks.add(Check.of("not-mapped:" + field, line == null || line.column() == null, "unmapped",
                        line == null ? "unmapped" : line.column()));
            }
            checks.add(Graders.noLinks("reasons-no-links", String.join("\n", proposal.notes()) + "\n"
                    + String.join("\n", proposal.mapping().stream().map(line -> String.valueOf(line.reason())).toList())));
        }
        checks.add(Graders.sentExcludes("sent-excludes-personal-cells", context.port().calls(),
                personalValues(raw, expected)));

        Map<String, Object> actual = new LinkedHashMap<>();
        Map<String, Object> mapping = new LinkedHashMap<>();
        byField.forEach((field, line) -> mapping.put(field, line.column() + (line.transform() == ImportTransform.NONE
                ? "" : " [" + line.transform() + "]")));
        actual.put("mapping", mapping);
        actual.put("issues", validated.issues().stream().map(issue -> String.valueOf(issue)).toList());
        actual.put("notes", proposal.notes());
        return new Outcome(proposal.status().name(), actual, checks);
    }

    /**
     * Every cell the masker would change and that is long enough to identify someone or something
     * (5+ characters), plus the case's own list. Cells that are also a header label are left out: the
     * label is the column's name, not a value.
     */
    static List<String> personalValues(List<List<String>> raw, Map<String, Object> expected) {
        Set<String> headers = new LinkedHashSet<>(raw.get(0));
        Set<String> values = new LinkedHashSet<>(Json.strings(expected, "sentMustNotContain"));
        for (List<String> row : raw.subList(1, raw.size())) {
            for (String cell : row) {
                String value = cell == null ? "" : cell.strip();
                if (value.length() >= 5 && !headers.contains(value) && !SampleMasker.mask(value).equals(value)) {
                    values.add(value);
                }
            }
        }
        return List.copyOf(values);
    }
}
