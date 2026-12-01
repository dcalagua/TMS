package com.ebim.tms.intelligence.application.smartimport;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Applies a validated mapping to rows: picks each field's cell (or constant), runs the transform,
 * then normalises the value by the field's kind. What comes out is text in the shape the owning
 * module's request expects ("12.5", "08:00", "2026-12-01", "CUSTOMER") plus the issues found.
 *
 * <p>The same normalisation runs on the commit side over the values the person sent back
 * ({@link #normalise}), so a value corrected inline is checked exactly like one read from the file.
 */
public final class RowTransformer {

    private static final Pattern PHONE = Pattern.compile("^[0-9+()\\s-]*$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    /** A row's canonical values and what the mapping and the kinds found wrong with them. */
    public record Mapped(int rowNumber, Map<String, String> values, List<RowIssue> issues) {
    }

    private RowTransformer() {
    }

    public static Mapped map(SmartImportTarget target, SourceGrid grid, SourceGrid.Row row, List<ColumnMapping> mapping) {
        Map<String, TargetField> fields = SmartImportSchema.byKey(target);
        Map<String, String> raw = new LinkedHashMap<>();
        List<RowIssue> issues = new ArrayList<>();
        for (ColumnMapping line : mapping) {
            TargetField field = fields.get(line.field());
            if (field == null) {
                continue;
            }
            String value = null;
            if (line.column() != null) {
                String cell = row.cell(grid.indexOf(line.column()));
                ImportTransform.Result result = line.transform().apply(cell);
                if (result.error() != null) {
                    issues.add(RowIssue.error(field.key(), result.error(), "'" + cell + "'"));
                } else {
                    value = result.value();
                }
            }
            if (CellValues.isBlank(value) && line.constant() != null) {
                value = line.constant();
            }
            if (!CellValues.isBlank(value)) {
                raw.put(field.key(), value);
            }
        }
        Normalised normalised = normalise(target, raw);
        issues.addAll(normalised.issues());
        return new Mapped(row.rowNumber(), normalised.values(), issues);
    }

    /** Values in the target's shape, and what could not be read. */
    public record Normalised(Map<String, String> values, List<RowIssue> issues) {
    }

    /** Normalises each value by its field's kind; unknown keys are dropped, blanks removed. */
    public static Normalised normalise(SmartImportTarget target, Map<String, String> input) {
        Map<String, TargetField> fields = SmartImportSchema.byKey(target);
        Map<String, String> values = new LinkedHashMap<>();
        List<RowIssue> issues = new ArrayList<>();
        for (TargetField field : fields.values()) {
            String raw = input == null ? null : input.get(field.key());
            if (CellValues.isBlank(raw)) {
                continue;
            }
            String text = raw.strip().replaceAll("\\s+", " ");
            Optional<String> value = read(field, text, issues);
            value.ifPresent(normalised -> {
                if (field.maxLength() > 0 && normalised.length() > field.maxLength()) {
                    issues.add(RowIssue.error(field.key(), "TOO_LONG",
                            normalised.length() + " characters, at most " + field.maxLength()));
                }
                values.put(field.key(), normalised);
            });
        }
        return new Normalised(values, issues);
    }

    private static Optional<String> read(TargetField field, String text, List<RowIssue> issues) {
        String key = field.key();
        return switch (field.kind()) {
            case TEXT, CODE -> Optional.of(text);
            case INTEGER -> {
                Optional<CellValues.ParsedNumber> number = CellValues.number(text);
                if (number.isEmpty()) {
                    issues.add(RowIssue.error(key, "INVALID_NUMBER", "'" + text + "'"));
                    yield Optional.empty();
                }
                BigDecimal value = number.get().value();
                if (value.signum() < 0) {
                    issues.add(RowIssue.error(key, "NEGATIVE", "'" + text + "'"));
                }
                BigDecimal rounded = value.setScale(0, java.math.RoundingMode.HALF_UP);
                if (rounded.compareTo(value) != 0) {
                    issues.add(RowIssue.warning(key, "ROUNDED", text + " -> " + rounded.toPlainString()));
                }
                yield Optional.of(rounded.toPlainString());
            }
            case DECIMAL -> {
                Optional<CellValues.ParsedNumber> number = CellValues.number(text);
                if (number.isEmpty()) {
                    issues.add(RowIssue.error(key, "INVALID_NUMBER", "'" + text + "'"));
                    yield Optional.empty();
                }
                if (number.get().value().signum() < 0) {
                    issues.add(RowIssue.error(key, "NEGATIVE", "'" + text + "'"));
                }
                String plain = CellValues.plain(number.get().value());
                if (number.get().ambiguous()) {
                    issues.add(RowIssue.warning(key, "AMBIGUOUS_NUMBER", text + " -> " + plain));
                }
                yield Optional.of(plain);
            }
            case LATITUDE, LONGITUDE -> {
                Optional<CellValues.ParsedNumber> number = CellValues.number(text);
                if (number.isEmpty()) {
                    issues.add(RowIssue.error(key, "INVALID_COORDINATES", "'" + text + "'"));
                    yield Optional.empty();
                }
                double degrees = number.get().value().doubleValue();
                double limit = field.kind() == FieldKind.LATITUDE ? 90 : 180;
                if (Math.abs(degrees) > limit) {
                    issues.add(RowIssue.error(key, "OUT_OF_RANGE", text));
                    yield Optional.empty();
                }
                if (degrees == 0) {
                    issues.add(RowIssue.warning(key, "ZERO_COORDINATE", text));
                }
                yield Optional.of(CellValues.plain(number.get().value()));
            }
            case TIME -> {
                Optional<String> time = CellValues.time(text);
                if (time.isEmpty()) {
                    issues.add(RowIssue.error(key, "INVALID_TIME", "'" + text + "'"));
                }
                yield time;
            }
            case DATE -> {
                Optional<String> date = CellValues.date(text).map(Object::toString);
                if (date.isEmpty()) {
                    issues.add(RowIssue.error(key, "INVALID_DATE", "'" + text + "'"));
                }
                yield date;
            }
            case PHONE -> {
                String phone = text.replace('.', ' ').replace('/', ' ').strip();
                if (!PHONE.matcher(phone).matches()) {
                    issues.add(RowIssue.error(key, "INVALID_PHONE", "'" + text + "'"));
                    yield Optional.empty();
                }
                yield Optional.of(phone);
            }
            case EMAIL -> {
                String email = text.toLowerCase(Locale.ROOT);
                if (!EMAIL.matcher(email).matches()) {
                    issues.add(RowIssue.error(key, "INVALID_EMAIL", "'" + text + "'"));
                    yield Optional.empty();
                }
                yield Optional.of(email);
            }
            case ENUM -> {
                Optional<String> value = EnumSynonyms.one(field, text);
                if (value.isEmpty()) {
                    issues.add(RowIssue.error(key, "INVALID_VALUE", "'" + text + "'"));
                }
                yield value;
            }
            case ENUM_LIST -> {
                Optional<String> value = EnumSynonyms.many(field, text).map(list -> String.join(",", list));
                if (value.isEmpty()) {
                    issues.add(RowIssue.error(key, "INVALID_VALUE", "'" + text + "'"));
                }
                yield value;
            }
        };
    }
}
