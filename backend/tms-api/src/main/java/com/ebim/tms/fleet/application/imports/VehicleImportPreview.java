package com.ebim.tms.fleet.application.imports;

import com.ebim.tms.fleet.domain.VehicleAvailabilityStatus;
import com.ebim.tms.shared.imports.ImportOutcome;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/** One vehicle's row in an import report, as the operator reviews it. */
@DeclaredNullability
public record VehicleImportPreview(
        @Nullable String code,
        ImportOutcome outcome,
        int rowNumber,
        @Nullable String licensePlate,
        @Nullable String carrierCode,
        @Nullable String vehicleTypeCode,
        @Nullable BigDecimal maxWeightOverrideKg,
        @Nullable BigDecimal maxVolumeOverrideM3,
        @Nullable Integer maxPalletsOverride,
        VehicleAvailabilityStatus availabilityStatus,
        @Nullable String externalReference) {

    static VehicleImportPreview from(VehicleImportCandidate candidate) {
        return new VehicleImportPreview(candidate.code(), candidate.outcome(), candidate.rowNumber(),
                candidate.licensePlate(), candidate.carrierCode(), candidate.vehicleTypeCode(),
                candidate.maxWeightOverrideKg(), candidate.maxVolumeOverrideM3(), candidate.maxPalletsOverride(),
                candidate.availabilityStatus(), candidate.externalReference());
    }
}
