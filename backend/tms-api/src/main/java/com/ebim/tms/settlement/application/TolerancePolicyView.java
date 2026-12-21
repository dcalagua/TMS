package com.ebim.tms.settlement.application;

import com.ebim.tms.settlement.domain.TolerancePolicy;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One tolerance policy (V64).
 *
 * @param carrierId   null for the company-wide default
 * @param carrierName null for the default, or when the carrier cannot be resolved
 */
@DeclaredNullability
public record TolerancePolicyView(
        UUID id,
        @Nullable UUID carrierId,
        @Nullable String carrierName,
        @Nullable BigDecimal absoluteAmount,
        @Nullable BigDecimal percentage,
        @Nullable String currency,
        boolean active,
        OffsetDateTime updatedAt) {

    static TolerancePolicyView of(TolerancePolicy policy, String carrierName) {
        return new TolerancePolicyView(policy.id(), policy.carrierId(), carrierName, policy.absoluteAmount(),
                policy.percentage(), policy.currency(), policy.active(), policy.updatedAt());
    }
}
