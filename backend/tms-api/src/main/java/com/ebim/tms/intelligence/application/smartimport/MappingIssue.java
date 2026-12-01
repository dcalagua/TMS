package com.ebim.tms.intelligence.application.smartimport;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * Something wrong (or worth knowing) about a mapping as a whole, before any row is read.
 *
 * @param field    the target field concerned, or {@code null}
 * @param column   the source column concerned, or {@code null}
 * @param severity {@code ERROR} blocks the import; {@code WARNING} and {@code INFO} do not
 * @param code     a stable code the screen words in Spanish
 * @param message  an English explanation, for logs and API clients
 */
public record MappingIssue(String field, String column, String severity, String code, String message) {

    static MappingIssue error(String field, String column, String code, String message) {
        return new MappingIssue(field, column, "ERROR", code, message);
    }

    static MappingIssue warning(String field, String column, String code, String message) {
        return new MappingIssue(field, column, "WARNING", code, message);
    }

    static MappingIssue info(String field, String column, String code, String message) {
        return new MappingIssue(field, column, "INFO", code, message);
    }

    @JsonIgnore
    public boolean blocking() {
        return "ERROR".equals(severity);
    }
}
