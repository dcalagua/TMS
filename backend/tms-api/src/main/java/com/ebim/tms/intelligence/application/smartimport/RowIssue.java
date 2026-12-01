package com.ebim.tms.intelligence.application.smartimport;

import com.fasterxml.jackson.annotation.JsonIgnore;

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
public record RowIssue(String field, String severity, String code, String message) {

    static RowIssue error(String field, String code, String message) {
        return new RowIssue(field, "ERROR", code, message);
    }

    static RowIssue warning(String field, String code, String message) {
        return new RowIssue(field, "WARNING", code, message);
    }

    static RowIssue info(String field, String code, String message) {
        return new RowIssue(field, "INFO", code, message);
    }

    @JsonIgnore
    public boolean isError() {
        return "ERROR".equals(severity);
    }

    @JsonIgnore
    public boolean isWarning() {
        return "WARNING".equals(severity);
    }
}
