package com.ebim.tms.masterdata.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/**
 * One batch of "geocode the locations that have no coordinates" (V79). Both fields optional.
 *
 * @param limit     how many to examine; capped by {@code tms.geocoding.bulk-batch-size}
 * @param afterCode continue after this location code - the {@code nextAfterCode} of the previous
 *                  report - so locations left unresolved are not examined again
 */
public record GeocodeMissingRequest(
        @Min(1) @Max(200) Integer limit,
        @Size(max = 32) String afterCode) {
}
