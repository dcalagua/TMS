package com.ebim.tms.intelligence.application.smartimport;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * What one commit batch did, row by row.
 *
 * @param created            rows written through the owning module's service
 * @param skipped            rows already in the master (by code, plate, document or order reference): no-op
 * @param failed             rows refused - by the preview's checks or by the module's own rules
 * @param withoutCoordinates locations created without a point: what «Geocodificar después» will place
 */
@DeclaredNullability
public record SmartImportCommitReport(
        SmartImportTarget target,
        int received,
        int created,
        int skipped,
        int failed,
        int withoutCoordinates,
        List<RowResult> rows) {

    /**
     * @param outcome   what happened to the row
     * @param code      the master's code (or the order's external reference)
     * @param id        the created master's id, when the module returns one
     * @param reference the created order's number, for orders
     * @param issues    why it failed, or why it was skipped
     */
    @DeclaredNullability
    public record RowResult(int rowNumber, Outcome outcome, @Nullable String code, @Nullable UUID id,
            @Nullable String reference, List<RowIssue> issues) {
    }

    /** What one row of a commit came to. */
    public enum Outcome {
        CREATED,
        SKIPPED_DUPLICATE,
        FAILED
    }
}
