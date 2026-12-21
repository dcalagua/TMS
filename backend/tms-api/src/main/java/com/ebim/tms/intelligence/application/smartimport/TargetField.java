package com.ebim.tms.intelligence.application.smartimport;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * One field of a smart-import target, as the mapping step and the model see it.
 *
 * @param key           the field's name in TMS ({@code code}, {@code licensePlate}, ...) - the same
 *                      name the owning module's request and import template use
 * @param kind          how the value is read and checked
 * @param required      the row cannot be written without it (after defaults and generated codes)
 * @param maxLength     the master's own column limit, or 0 when not a text field
 * @param unit          {@code KG}, {@code M3} or {@code MIN} for a quantity, else {@code null}; decides
 *                      which unit conversions apply
 * @param allowedValues the closed list of an {@link FieldKind#ENUM}/{@link FieldKind#ENUM_LIST} field
 * @param generated     when left unmapped, TMS fills it (a code derived from the file and the row)
 * @param hint          one English sentence for the model about what the field holds
 */
@DeclaredNullability
public record TargetField(
        String key,
        FieldKind kind,
        boolean required,
        int maxLength,
        @Nullable QuantityUnit unit,
        List<String> allowedValues,
        boolean generated,
        String hint) {

    public TargetField {
        allowedValues = allowedValues == null ? List.of() : List.copyOf(allowedValues);
    }

    static TargetField of(String key, FieldKind kind, boolean required, int maxLength, String hint) {
        return new TargetField(key, kind, required, maxLength, null, List.of(), false, hint);
    }

    static TargetField quantity(String key, FieldKind kind, @Nullable QuantityUnit unit, String hint) {
        return new TargetField(key, kind, false, 0, unit, List.of(), false, hint);
    }

    static TargetField choice(String key, FieldKind kind, boolean required, List<String> values, String hint) {
        return new TargetField(key, kind, required, 0, null, values, false, hint);
    }

    static TargetField generatedCode(String key, String hint) {
        return new TargetField(key, FieldKind.CODE, true, 32, null, List.of(), true, hint);
    }
}
