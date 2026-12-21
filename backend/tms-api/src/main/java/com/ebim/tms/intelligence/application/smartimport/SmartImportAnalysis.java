package com.ebim.tms.intelligence.application.smartimport;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * What the importer understood of a file: its columns, the proposed (or given) mapping with what is
 * wrong with it, and a preview of every row. Nothing has been written.
 *
 * @param fileHash      SHA-256 of the upload; the commit sends it back as the namespace of generated
 *                      codes, which is what makes committing the same file twice a no-op
 * @param columns       per column: shape, fill, distinct count and the masked samples the model may see
 * @param examples      per column, up to three cells as written - the person's own data, shown back to
 *                      them only, never sent to the model
 * @param fields        the target's fields, for the mapping dropdowns
 * @param mapping       the mapping the preview used, after validation
 * @param mappingSource {@code AI} when the model proposed it (completed by the preset), {@code PRESET}
 *                      when it did not, {@code MANUAL} when the person sent it
 * @param aiStatus      {@code GENERATED}, a reason the model was not used ({@code COMPANY_DISABLED},
 *                      {@code BUDGET_EXHAUSTED}, {@code NOT_PERMITTED}...) or {@code NOT_REQUESTED}
 * @param aiNotes       the model's notes for the person, Spanish, verify before acting
 * @param rows          every data row, previewed
 * @param duplicateCheckComplete false when the company has so many masters that the check by name,
 *                      plate or document only saw part of them
 */
@DeclaredNullability
public record SmartImportAnalysis(
        SmartImportTarget target,
        ImportPreset preset,
        String fileName,
        String fileHash,
        int rowCount,
        List<String> headers,
        List<ColumnProfile> columns,
        Map<String, List<String>> examples,
        List<TargetField> fields,
        List<ColumnMapping> mapping,
        List<MappingIssue> mappingIssues,
        List<String> unusedColumns,
        boolean mappingBlocking,
        MappingSource mappingSource,
        String aiStatus,
        @Nullable String aiModel,
        List<String> aiNotes,
        Summary summary,
        @Nullable Geocoding geocoding,
        boolean duplicateCheckComplete,
        List<PreviewRow> rows) {

    /** Row counts by status. */
    @DeclaredNullability
    public record Summary(int total, int valid, int warnings, int errors, int duplicates) {

        static Summary of(List<PreviewRow> rows) {
            int valid = 0;
            int warnings = 0;
            int errors = 0;
            int duplicates = 0;
            for (PreviewRow row : rows) {
                switch (row.status()) {
                    case VALID -> valid++;
                    case WARNING -> warnings++;
                    case ERROR -> errors++;
                    case DUPLICATE -> duplicates++;
                }
            }
            return new Summary(rows.size(), valid, warnings, errors, duplicates);
        }
    }

    /**
     * The geocoding plan of a location import; {@code null} for other targets.
     *
     * @param provider            the configured geocoder, or {@code NONE}
     * @param available           whether it can be used now
     * @param withCoordinates     rows that bring their own point
     * @param toGeocode           rows with an address and no point: «Geocodificar después» places them
     *                            with the bulk geocoder; its ambiguous answers can be re-read with the
     *                            AI address normaliser (IA-5) and wait for a person's «Aplicar»
     * @param withoutAddress      rows with neither
     */
    @DeclaredNullability
    public record Geocoding(String provider, boolean available, int withCoordinates, int toGeocode,
            int withoutAddress) {
    }
}
