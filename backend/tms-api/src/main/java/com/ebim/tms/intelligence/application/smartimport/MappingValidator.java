package com.ebim.tms.intelligence.application.smartimport;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Checks a mapping - proposed by the model, a preset or the person - against the target schema and
 * the file's columns. Java decides here: a field that does not exist, a column that is not in the
 * file, a transform that does not fit the field or a constant outside a closed list is an error, and
 * the line is dropped from the mapping the preview uses.
 */
public final class MappingValidator {

    /** The cleaned mapping, everything found wrong with it, and the columns nothing reads. */
    public record Check(List<ColumnMapping> mapping, List<MappingIssue> issues, List<String> unusedColumns) {

        public boolean blocking() {
            return issues.stream().anyMatch(MappingIssue::blocking);
        }
    }

    private MappingValidator() {
    }

    public static Check validate(SmartImportTarget target, List<String> headers, List<ColumnMapping> proposed) {
        Map<String, TargetField> fields = SmartImportSchema.byKey(target);
        Set<String> headerSet = new HashSet<>(headers);
        List<MappingIssue> issues = new ArrayList<>();
        Map<String, ColumnMapping> accepted = new LinkedHashMap<>();
        Map<String, List<String>> fieldsByColumn = new HashMap<>();

        for (ColumnMapping line : proposed == null ? List.<ColumnMapping>of() : proposed) {
            if (line == null || line.field() == null) {
                continue;
            }
            TargetField field = fields.get(line.field());
            if (field == null) {
                issues.add(MappingIssue.error(line.field(), line.column(), "UNKNOWN_FIELD",
                        "'" + line.field() + "' is not a field of " + target + "."));
                continue;
            }
            if (accepted.containsKey(field.key())) {
                issues.add(MappingIssue.error(field.key(), line.column(), "DUPLICATE_FIELD",
                        "'" + field.key() + "' is mapped more than once; the first line is kept."));
                continue;
            }
            if (line.column() != null && !headerSet.contains(line.column())) {
                issues.add(MappingIssue.error(field.key(), line.column(), "UNKNOWN_COLUMN",
                        "The file has no column '" + line.column() + "'."));
                continue;
            }
            if (!line.transform().appliesTo(field)) {
                issues.add(MappingIssue.error(field.key(), line.column(), "TRANSFORM_NOT_ALLOWED",
                        line.transform() + " cannot feed '" + field.key() + "'."));
                continue;
            }
            ColumnMapping cleaned = line;
            if (line.constant() != null) {
                Optional<String> constant = constant(field, line.constant());
                if (constant.isEmpty()) {
                    issues.add(MappingIssue.error(field.key(), line.column(), "INVALID_CONSTANT",
                            "'" + line.constant() + "' is not a valid value for '" + field.key() + "'."));
                    cleaned = line.withConstant(null);
                } else {
                    cleaned = line.withConstant(constant.get());
                }
            }
            if (cleaned.reason() != null && cleaned.reason().length() > 200) {
                cleaned = new ColumnMapping(cleaned.field(), cleaned.column(), cleaned.transform(), cleaned.constant(),
                        cleaned.confidence(), cleaned.source(), cleaned.reason().substring(0, 200));
            }
            if (cleaned.isEmpty()) {
                continue;
            }
            accepted.put(field.key(), cleaned);
            if (cleaned.column() != null) {
                fieldsByColumn.computeIfAbsent(cleaned.column(), column -> new ArrayList<>()).add(field.key());
            }
        }

        for (TargetField field : fields.values()) {
            if (!field.required() || accepted.containsKey(field.key())) {
                continue;
            }
            if (field.generated()) {
                issues.add(MappingIssue.info(field.key(), null, generatedCode(target),
                        "'" + field.key() + "' is not in the file; TMS will derive it for each row."));
            } else {
                issues.add(MappingIssue.error(field.key(), null, "REQUIRED_FIELD_UNMAPPED",
                        "'" + field.key() + "' is required: map a column or give a value for every row."));
            }
        }

        pairCheck(accepted, issues, "latitude", "longitude", true);
        pairCheck(accepted, issues, "windowStart", "windowEnd", false);

        for (Map.Entry<String, List<String>> entry : fieldsByColumn.entrySet()) {
            List<String> readers = entry.getValue();
            boolean split = readers.stream().allMatch(key -> MappingPresets.isSplit(accepted.get(key).transform()));
            if (readers.size() > 1 && !split) {
                issues.add(MappingIssue.warning(String.join(",", readers), entry.getKey(), "COLUMN_REUSED",
                        "Column '" + entry.getKey() + "' feeds several fields: " + readers + "."));
            }
        }

        List<String> unused = headers.stream().filter(header -> !fieldsByColumn.containsKey(header)).toList();
        List<ColumnMapping> ordered = new ArrayList<>();
        for (TargetField field : fields.values()) {
            if (accepted.containsKey(field.key())) {
                ordered.add(accepted.get(field.key()));
            }
        }
        return new Check(ordered, issues, unused);
    }

    /** The constant as the field stores it: an enum value from its Spanish word, a list, a number. */
    static Optional<String> constant(TargetField field, String raw) {
        return switch (field.kind()) {
            case ENUM -> EnumSynonyms.one(field, raw);
            case ENUM_LIST -> EnumSynonyms.many(field, raw).map(values -> String.join(",", values));
            case INTEGER, DECIMAL, LATITUDE, LONGITUDE -> CellValues.number(raw).map(n -> CellValues.plain(n.value()));
            case TIME -> CellValues.time(raw);
            case DATE -> CellValues.date(raw).map(Object::toString);
            default -> field.maxLength() > 0 && raw.length() > field.maxLength() ? Optional.empty() : Optional.of(raw);
        };
    }

    private static String generatedCode(SmartImportTarget target) {
        return switch (target) {
            case VEHICLES -> "CODE_FROM_PLATE";
            case DRIVERS -> "CODE_FROM_DOCUMENT";
            case ORDERS -> "ONE_ORDER_PER_ROW";
            default -> "AUTO_CODE";
        };
    }

    private static void pairCheck(Map<String, ColumnMapping> accepted, List<MappingIssue> issues, String first,
            String second, boolean blocking) {
        boolean hasFirst = accepted.containsKey(first);
        boolean hasSecond = accepted.containsKey(second);
        if (hasFirst == hasSecond) {
            return;
        }
        String missing = hasFirst ? second : first;
        String message = "'" + first + "' and '" + second + "' go together; '" + missing + "' is not mapped.";
        issues.add(blocking ? MappingIssue.error(missing, null, "PAIR_INCOMPLETE", message)
                : MappingIssue.warning(missing, null, "PAIR_INCOMPLETE", message));
    }
}
