package com.ebim.tms.intelligence.application.smartimport;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * One row of the file as it would be imported.
 *
 * @param rowNumber the row in the person's spreadsheet (header included)
 * @param status    the row's verdict
 * @param values    the target fields after mapping, transforms and normalisation - what the commit
 *                  sends back, possibly corrected inline by the person
 * @param issues    what was found, by field
 * @param duplicate the existing master this row matches, or {@code null}
 * @param geocode   for a location without coordinates, how it would get them; {@code null} otherwise
 */
@DeclaredNullability
public record PreviewRow(
        int rowNumber,
        RowStatus status,
        Map<String, String> values,
        List<RowIssue> issues,
        @Nullable Duplicate duplicate,
        @Nullable Geocode geocode) {

    /**
     * @param kind         what the row matches
     * @param existingCode the matching master's code, or the earlier row's number for {@code IN_FILE}
     * @param existingName its name, when it has one
     */
    @DeclaredNullability
    public record Duplicate(Kind kind, String existingCode, @Nullable String existingName) {

        /** Same code, plate or document as a record the company already has: importing it is a no-op. */
        public boolean alreadyInMaster() {
            return kind == Kind.CODE || kind == Kind.PLATE || kind == Kind.DOCUMENT;
        }

        /** What a row is a duplicate of. */
        public enum Kind {
            /** Same code: skipped on import. */
            CODE,
            /** Another code, same normalised name and address: probably the same place. */
            NAME_ADDRESS,
            /** Same document number under another code. */
            DOCUMENT,
            /** Same plate under another code. */
            PLATE,
            /** An earlier row of this file. */
            IN_FILE
        }
    }

    /**
     * @param plan  how the location would get its point
     * @param query the one-line address the geocoder would be asked, built in Java from the parts
     */
    @DeclaredNullability
    public record Geocode(Plan plan, @Nullable String query) {

        /** How a location row would get its coordinates. */
        public enum Plan {
            HAS_COORDINATES,
            WILL_GEOCODE,
            NO_ADDRESS,
            GEOCODER_OFF
        }
    }

    static RowStatus statusOf(List<RowIssue> issues, @Nullable Duplicate duplicate) {
        if (issues.stream().anyMatch(RowIssue::isError)) {
            return RowStatus.ERROR;
        }
        if (duplicate != null && duplicate.alreadyInMaster()) {
            return RowStatus.DUPLICATE;
        }
        return issues.stream().anyMatch(RowIssue::isWarning) ? RowStatus.WARNING : RowStatus.VALID;
    }
}
