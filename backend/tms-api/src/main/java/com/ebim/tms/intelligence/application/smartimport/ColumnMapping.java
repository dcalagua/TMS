package com.ebim.tms.intelligence.application.smartimport;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.jspecify.annotations.Nullable;

/**
 * One line of a mapping: where a target field's value comes from.
 *
 * @param field      the target field's key ({@link TargetField#key()})
 * @param column     the source column's label ({@link SourceGrid#headers()}), or {@code null} when the
 *                   field takes {@link #constant} for every row
 * @param transform  what is done to the cell first; {@code null} reads as {@link ImportTransform#NONE}
 * @param constant   the value for every row when {@code column} is null, and the fallback for a blank
 *                   cell when it is not
 * @param confidence how sure the proposer was; {@code null} for a line the person wrote
 * @param source     who proposed it
 * @param reason     a short note from the proposer (Spanish, for the person); never instructions
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@DeclaredNullability
public record ColumnMapping(
        String field,
        @Nullable String column,
        ImportTransform transform,
        @Nullable String constant,
        @Nullable MappingConfidence confidence,
        MappingSource source,
        @Nullable String reason) {

    public ColumnMapping {
        transform = transform == null ? ImportTransform.NONE : transform;
        column = column == null || column.isBlank() ? null : column;
        constant = constant == null || constant.isBlank() ? null : constant.strip();
        source = source == null ? MappingSource.MANUAL : source;
        reason = reason == null || reason.isBlank() ? null : reason.strip();
    }

    public static ColumnMapping column(String field, String column, ImportTransform transform,
            MappingConfidence confidence, MappingSource source, String reason) {
        return new ColumnMapping(field, column, transform, null, confidence, source, reason);
    }

    public static ColumnMapping constant(String field, String value, MappingSource source) {
        return new ColumnMapping(field, null, ImportTransform.NONE, value, MappingConfidence.HIGH, source, null);
    }

    public ColumnMapping withConstant(String value) {
        return new ColumnMapping(field, column, transform, value, confidence, source, reason);
    }

    @JsonIgnore
    public boolean isEmpty() {
        return column == null && constant == null;
    }
}
