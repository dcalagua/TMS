package com.ebim.tms.intelligence.application.smartimport;

import java.util.List;
import java.util.Map;

/**
 * One row of the file as it would be imported.
 *
 * @param rowNumber the row in the person's spreadsheet (header included)
 * @param status    {@code VALID}, {@code WARNING}, {@code ERROR} or {@code DUPLICATE} (already in the
 *                  master by its code: importing it is a no-op)
 * @param values    the target fields after mapping, transforms and normalisation - what the commit
 *                  sends back, possibly corrected inline by the person
 * @param issues    what was found, by field
 * @param duplicate the existing master this row matches, or {@code null}
 * @param geocode   for a location without coordinates, how it would get them; {@code null} otherwise
 */
public record PreviewRow(
        int rowNumber,
        String status,
        Map<String, String> values,
        List<RowIssue> issues,
        Duplicate duplicate,
        Geocode geocode) {

    public static final String VALID = "VALID";
    public static final String WARNING = "WARNING";
    public static final String ERROR = "ERROR";
    public static final String DUPLICATE = "DUPLICATE";

    /**
     * @param kind         {@code CODE} (same code: skipped on import), {@code NAME_ADDRESS} (another
     *                     code, same normalised name and address: probably the same place),
     *                     {@code DOCUMENT} / {@code PLATE} (same identity under another code),
     *                     {@code IN_FILE} (an earlier row of this file)
     * @param existingCode the matching master's code, or the earlier row's number for {@code IN_FILE}
     * @param existingName its name, when it has one
     */
    public record Duplicate(String kind, String existingCode, String existingName) {

        /** Same code, plate or document as a record the company already has: importing it is a no-op. */
        public boolean alreadyInMaster() {
            return "CODE".equals(kind) || "PLATE".equals(kind) || "DOCUMENT".equals(kind);
        }
    }

    /**
     * @param plan  {@code HAS_COORDINATES}, {@code WILL_GEOCODE}, {@code NO_ADDRESS} or
     *              {@code GEOCODER_OFF}
     * @param query the one-line address the geocoder would be asked, built in Java from the parts
     */
    public record Geocode(String plan, String query) {
    }

    static String statusOf(List<RowIssue> issues, Duplicate duplicate) {
        if (issues.stream().anyMatch(RowIssue::isError)) {
            return ERROR;
        }
        if (duplicate != null && duplicate.alreadyInMaster()) {
            return DUPLICATE;
        }
        return issues.stream().anyMatch(RowIssue::isWarning) ? WARNING : VALID;
    }
}
