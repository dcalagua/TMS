package com.ebim.tms.intelligence.application.smartimport;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.fasterxml.jackson.annotation.JsonIgnore;
import org.jspecify.annotations.Nullable;

/**
 * Something about one row.
 *
 * @param field    the target field concerned, or {@code null} for the whole row
 * @param severity {@code ERROR} (the row cannot be imported as it is), {@code WARNING} (it can, but
 *                 look) or {@code INFO}
 * @param code     a stable code the screen words in Spanish ({@code REQUIRED}, {@code INVALID_TIME},
 *                 {@code EXISTS}, {@code POSSIBLE_DUPLICATE}, {@code MASTER_RULE}...)
 * @param message  an English detail: the value that failed, or the owning module's own message
 */
@DeclaredNullability
public record RowIssue(@Nullable String field, IssueSeverity severity, String code, @Nullable String message) {

    static RowIssue error(String field, String code, String message) {
        return new RowIssue(field, IssueSeverity.ERROR, code, message);
    }

    static RowIssue warning(String field, String code, String message) {
        return new RowIssue(field, IssueSeverity.WARNING, code, message);
    }

    static RowIssue info(String field, String code, String message) {
        return new RowIssue(field, IssueSeverity.INFO, code, message);
    }

    @JsonIgnore
    public boolean isError() {
        return severity == IssueSeverity.ERROR;
    }

    @JsonIgnore
    public boolean isWarning() {
        return severity == IssueSeverity.WARNING;
    }
}
