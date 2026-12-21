package com.ebim.tms.fleet.application.imports;

import com.ebim.tms.fleet.domain.VehicleBodyType;
import com.ebim.tms.shared.imports.ImportOutcome;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/** One vehicle type's row in an import report, as the operator reviews it. */
@DeclaredNullability
public record VehicleTypeImportPreview(
        @Nullable String code,
        ImportOutcome outcome,
        int rowNumber,
        @Nullable String name,
        @Nullable BigDecimal maxWeightKg,
        @Nullable BigDecimal maxVolumeM3,
        int maxPallets,
        @Nullable BigDecimal lengthM,
        @Nullable BigDecimal widthM,
        @Nullable BigDecimal heightM,
        @Nullable VehicleBodyType bodyType,
        boolean temperatureControlled,
        @Nullable BigDecimal minTemperatureCelsius,
        @Nullable BigDecimal maxTemperatureCelsius,
        @Nullable Integer axles) {

    static VehicleTypeImportPreview from(VehicleTypeImportCandidate candidate) {
        return new VehicleTypeImportPreview(candidate.code(), candidate.outcome(), candidate.rowNumber(),
                candidate.name(), candidate.maxWeightKg(), candidate.maxVolumeM3(), candidate.maxPallets(),
                candidate.lengthM(), candidate.widthM(), candidate.heightM(), candidate.bodyType(),
                candidate.temperatureControlled(), candidate.minTemperatureCelsius(),
                candidate.maxTemperatureCelsius(), candidate.axles());
    }
}
