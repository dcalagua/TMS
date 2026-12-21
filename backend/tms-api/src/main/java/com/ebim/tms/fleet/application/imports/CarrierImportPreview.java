package com.ebim.tms.fleet.application.imports;

import com.ebim.tms.shared.imports.ImportOutcome;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import org.jspecify.annotations.Nullable;

/** One carrier's row in an import report, as the operator reviews it. */
@DeclaredNullability
public record CarrierImportPreview(
        @Nullable String code,
        ImportOutcome outcome,
        int rowNumber,
        @Nullable String businessName,
        @Nullable String taxIdType,
        @Nullable String taxIdValue,
        @Nullable String contactName,
        @Nullable String phone,
        @Nullable String email,
        @Nullable String externalReference) {

    static CarrierImportPreview from(CarrierImportCandidate candidate) {
        return new CarrierImportPreview(candidate.code(), candidate.outcome(), candidate.rowNumber(),
                candidate.businessName(), candidate.taxIdType(), candidate.taxIdValue(), candidate.contactName(),
                candidate.phone(), candidate.email(), candidate.externalReference());
    }
}
