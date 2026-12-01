package com.ebim.tms.intelligence.application.smartimport;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;

/**
 * One batch of confirmed rows to write. The screen sends the rows the person selected, in batches of
 * at most {@link #MAX_ROWS}, with the values the preview produced (and any inline correction).
 * Every value is checked again here exactly as in the preview, and written through the owning
 * module's own service - the request is a person filling forms faster, never a bypass.
 *
 * @param fileHash the analysed file's SHA-256 - the namespace of codes generated for rows without one,
 *                 so re-sending a batch (a retry, a double click, a second tab) creates nothing twice
 * @param preset   decides the external system written beside an external reference
 */
public record SmartImportCommitRequest(
        @NotNull SmartImportTarget target,
        @NotNull @Pattern(regexp = "^[0-9a-f]{64}$", message = "must be the SHA-256 the analysis returned")
        String fileHash,
        ImportPreset preset,
        @NotNull @Size(min = 1, max = MAX_ROWS) List<@Valid @NotNull Row> rows) {

    public static final int MAX_ROWS = 200;

    /**
     * @param rowNumber the row in the person's spreadsheet, as the preview numbered it
     * @param values    the target fields by key; unknown keys are ignored
     */
    public record Row(@Min(2) int rowNumber, @NotNull @Size(max = 40) Map<String, @Size(max = 1000) String> values) {
    }
}
