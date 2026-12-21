package com.ebim.tms.intelligence.application.smartimport;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.fasterxml.jackson.annotation.JsonIgnore;
import org.jspecify.annotations.Nullable;

/**
 * Something wrong (or worth knowing) about a mapping as a whole, before any row is read.
 *
 * @param field    the target field concerned, or {@code null}
 * @param column   the source column concerned, or {@code null}
 * @param severity {@code ERROR} blocks the import; {@code WARNING} and {@code INFO} do not
 * @param code     a stable code the screen words in Spanish
 * @param message  an English explanation, for logs and API clients
 */
@DeclaredNullability
public record MappingIssue(@Nullable String field, @Nullable String column, IssueSeverity severity, String code,
        String message) {

    static MappingIssue error(String field, String column, String code, String message) {
        return new MappingIssue(field, column, IssueSeverity.ERROR, code, message);
    }

    static MappingIssue warning(String field, String column, String code, String message) {
        return new MappingIssue(field, column, IssueSeverity.WARNING, code, message);
    }

    static MappingIssue info(String field, String column, String code, String message) {
        return new MappingIssue(field, column, IssueSeverity.INFO, code, message);
    }

    @JsonIgnore
    public boolean blocking() {
        return severity == IssueSeverity.ERROR;
    }
}
