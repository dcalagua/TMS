package com.ebim.tms.intelligence.application.smartimport;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;
import java.util.Set;

/**
 * The closed set of things a mapping may do to a cell before the target field reads it. The model
 * may only <em>choose</em> one of these (its schema's enum); what each does is Java, here.
 *
 * <p>A transform returns the new text or a {@link Result#error} code; it never throws. The field's
 * own normalisation ({@link CellValues#number}, {@link CellValues#time}...) still runs afterwards,
 * so {@link #NONE} on a time field happily reads "8:00 am".
 */
public enum ImportTransform {

    /** Trim only. */
    NONE(null, null),
    UPPERCASE(null, null),
    TITLE_CASE(null, null),
    /** Drop "Distrito de / Comuna de" and fix the case. */
    DISTRICT(null, null),
    /** The start of a "08:00-12:00" window. */
    RANGE_START(Set.of(FieldKind.TIME), null),
    /** The end of a "08:00-12:00" window. */
    RANGE_END(Set.of(FieldKind.TIME), null),
    /** The given names of "Juan Carlos Pérez Soto". */
    SPLIT_FIRST_NAME(Set.of(FieldKind.TEXT), null),
    /** The surnames of "Juan Carlos Pérez Soto". */
    SPLIT_LAST_NAME(Set.of(FieldKind.TEXT), null),
    /** The latitude of a "lat, lng" cell. */
    LATLNG_LAT(Set.of(FieldKind.LATITUDE), null),
    /** The longitude of a "lat, lng" cell. */
    LATLNG_LNG(Set.of(FieldKind.LONGITUDE), null),
    /** Digits only (and a leading +): phones, document numbers. */
    DIGITS(Set.of(FieldKind.PHONE, FieldKind.CODE, FieldKind.TEXT), null),
    TONNES_TO_KG(Set.of(FieldKind.DECIMAL, FieldKind.INTEGER), QuantityUnit.KG),
    GRAMS_TO_KG(Set.of(FieldKind.DECIMAL, FieldKind.INTEGER), QuantityUnit.KG),
    LITRES_TO_M3(Set.of(FieldKind.DECIMAL, FieldKind.INTEGER), QuantityUnit.M3),
    CM3_TO_M3(Set.of(FieldKind.DECIMAL, FieldKind.INTEGER), QuantityUnit.M3),
    HOURS_TO_MINUTES(Set.of(FieldKind.DECIMAL, FieldKind.INTEGER), QuantityUnit.MIN),
    SECONDS_TO_MINUTES(Set.of(FieldKind.DECIMAL, FieldKind.INTEGER), QuantityUnit.MIN);

    /** Text transforms: they make sense on words, not on numbers, times or coordinates. */
    private static final Set<FieldKind> TEXTUAL = Set.of(FieldKind.TEXT, FieldKind.CODE, FieldKind.ENUM,
            FieldKind.ENUM_LIST, FieldKind.EMAIL, FieldKind.PHONE);

    private final Set<FieldKind> kinds;
    private final QuantityUnit unit;

    ImportTransform(Set<FieldKind> kinds, QuantityUnit unit) {
        this.kinds = kinds;
        this.unit = unit;
    }

    /** Whether this transform may feed {@code field}: kinds, and for a unit conversion, the field's unit. */
    public boolean appliesTo(TargetField field) {
        if (this == NONE) {
            return true;
        }
        if (this == UPPERCASE || this == TITLE_CASE || this == DISTRICT) {
            return TEXTUAL.contains(field.kind()) && (this != DISTRICT || field.kind() == FieldKind.TEXT);
        }
        if (!kinds.contains(field.kind())) {
            return false;
        }
        return unit == null || unit == field.unit();
    }

    /**
     * @param value the transformed text, or {@code null} when the cell is blank or unreadable
     * @param error an issue code when the cell could not be transformed, else {@code null}
     */
    public record Result(String value, String error) {
        static Result of(String value) {
            return new Result(value, null);
        }

        static Result error(String code) {
            return new Result(null, code);
        }
    }

    public Result apply(String raw) {
        if (CellValues.isBlank(raw)) {
            return Result.of(null);
        }
        String text = raw.strip();
        return switch (this) {
            case NONE -> Result.of(text);
            case UPPERCASE -> Result.of(text.toUpperCase(java.util.Locale.ROOT));
            case TITLE_CASE -> Result.of(CellValues.titleCase(text));
            case DISTRICT -> Result.of(CellValues.district(text));
            case RANGE_START, RANGE_END -> CellValues.timeRange(text)
                    .map(range -> Result.of(this == RANGE_START ? range[0] : range[1]))
                    .orElseGet(() -> Result.error("INVALID_RANGE"));
            case SPLIT_FIRST_NAME -> Result.of(blankToNull(CellValues.splitName(text)[0]));
            case SPLIT_LAST_NAME -> Result.of(blankToNull(CellValues.splitName(text)[1]));
            case LATLNG_LAT, LATLNG_LNG -> CellValues.latLng(text)
                    .map(pair -> Result.of(this == LATLNG_LAT ? pair[0] : pair[1]))
                    .orElseGet(() -> Result.error("INVALID_COORDINATES"));
            case DIGITS -> Result.of(blankToNull(CellValues.digits(text)));
            case TONNES_TO_KG -> scale(text, BigDecimal.valueOf(1000), false);
            case GRAMS_TO_KG -> scale(text, BigDecimal.valueOf(1000), true);
            case LITRES_TO_M3 -> scale(text, BigDecimal.valueOf(1000), true);
            case CM3_TO_M3 -> scale(text, BigDecimal.valueOf(1_000_000), true);
            case HOURS_TO_MINUTES -> scale(text, BigDecimal.valueOf(60), false);
            case SECONDS_TO_MINUTES -> scale(text, BigDecimal.valueOf(60), true);
        };
    }

    private static Result scale(String text, BigDecimal factor, boolean divide) {
        Optional<CellValues.ParsedNumber> parsed = CellValues.number(text);
        if (parsed.isEmpty()) {
            return Result.error("INVALID_NUMBER");
        }
        BigDecimal value = parsed.get().value();
        BigDecimal converted = divide ? value.divide(factor, 6, RoundingMode.HALF_UP) : value.multiply(factor);
        return Result.of(CellValues.plain(converted));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
