package com.ebim.tms.intelligence.application.smartimport;

import java.util.List;
import java.util.UUID;

/**
 * What one commit batch did, row by row.
 *
 * @param created            rows written through the owning module's service
 * @param skipped            rows already in the master (by code, plate, document or order reference): no-op
 * @param failed             rows refused - by the preview's checks or by the module's own rules
 * @param withoutCoordinates locations created without a point: what «Geocodificar después» will place
 */
public record SmartImportCommitReport(
        SmartImportTarget target,
        int received,
        int created,
        int skipped,
        int failed,
        int withoutCoordinates,
        List<RowResult> rows) {

    public static final String CREATED = "CREATED";
    public static final String SKIPPED_DUPLICATE = "SKIPPED_DUPLICATE";
    public static final String FAILED = "FAILED";

    /**
     * @param outcome   {@code CREATED}, {@code SKIPPED_DUPLICATE} or {@code FAILED}
     * @param code      the master's code (or the order's external reference)
     * @param id        the created master's id, when the module returns one
     * @param reference the created order's number, for orders
     * @param issues    why it failed, or why it was skipped
     */
    public record RowResult(int rowNumber, String outcome, String code, UUID id, String reference,
            List<RowIssue> issues) {
    }
}
