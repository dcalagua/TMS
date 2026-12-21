package com.ebim.tms.settlement.application;

import com.ebim.tms.settlement.domain.GlAccountMapping;
import com.ebim.tms.settlement.domain.GlConcept;
import com.ebim.tms.settlement.domain.GlScopeType;
import com.ebim.tms.settlement.domain.tax.WithholdingKind;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A GL account mapping (V65), with the name of the origin or route it is scoped to. */
@DeclaredNullability
public record GlAccountMappingView(
        UUID id,
        GlConcept concept,
        /** ADR-027: the withholding a WITHHOLDING_PAYABLE mapping books; null = every kind. */
        @Nullable WithholdingKind withholdingKind,
        GlScopeType scopeType,
        @Nullable UUID scopeId,
        @Nullable String scopeName,
        String accountCode,
        @Nullable String costCenterCode,
        boolean active,
        OffsetDateTime updatedAt) {

    public static GlAccountMappingView of(GlAccountMapping mapping, String scopeName) {
        return new GlAccountMappingView(mapping.id(), mapping.concept(), mapping.withholdingKind(),
                mapping.scopeType(), mapping.scopeId(), scopeName, mapping.accountCode(),
                mapping.costCenterCode(), mapping.active(), mapping.updatedAt());
    }
}
