package com.ebim.tms.masterdata.application.imports;

import com.ebim.tms.masterdata.domain.LocationRole;
import com.ebim.tms.masterdata.domain.LocationType;
import com.ebim.tms.shared.imports.ImportOutcome;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/** One location's row in an import report, as the operator reviews it. */
@DeclaredNullability
public record LocationImportPreview(
        @Nullable String code,
        ImportOutcome outcome,
        int rowNumber,
        @Nullable String name,
        @Nullable LocationType type,
        Set<LocationRole> roles,
        @Nullable String zoneCode,
        String country,
        String timeZone,
        @Nullable BigDecimal latitude,
        @Nullable BigDecimal longitude,
        int serviceTimeMinutes,
        @Nullable String externalSystem,
        @Nullable String externalReference) {

    static LocationImportPreview from(LocationImportCandidate candidate) {
        return new LocationImportPreview(candidate.code(), candidate.outcome(), candidate.rowNumber(),
                candidate.name(), candidate.type(), candidate.roles(), candidate.zoneCode(), candidate.country(),
                candidate.timeZone(), candidate.latitude(), candidate.longitude(), candidate.serviceTimeMinutes(),
                candidate.externalSystem(), candidate.externalReference());
    }
}
