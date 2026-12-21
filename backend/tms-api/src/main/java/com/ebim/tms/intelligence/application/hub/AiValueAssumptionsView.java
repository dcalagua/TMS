package com.ebim.tms.intelligence.application.hub;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * {@link AiValueAssumptions} as the hub answers it, every default already filled. Apart from the record
 * {@code PUT /intelligence/hub/settings} reads, where a missing field means its default: the request may leave
 * holes, the answer never does.
 */
@DeclaredNullability
public record AiValueAssumptionsView(
        @Nullable BigDecimal costPerKm,
        String currency,
        int planningMinutesPerOptimizedTrip,
        int minutesPerDocumentRead,
        int minutesPerOrderIntake,
        @Nullable BigDecimal hourlyLaborCost,
        @Nullable BigDecimal fallbackEmissionFactorKgPerKm,
        @Nullable BigDecimal aiCostPerMillionTokens,
        String aiCostCurrency) {

    public static AiValueAssumptionsView from(AiValueAssumptions assumptions) {
        return new AiValueAssumptionsView(assumptions.costPerKm(), assumptions.currency(),
                assumptions.planningMinutesPerOptimizedTrip(), assumptions.minutesPerDocumentRead(),
                assumptions.minutesPerOrderIntake(), assumptions.hourlyLaborCost(),
                assumptions.fallbackEmissionFactorKgPerKm(), assumptions.aiCostPerMillionTokens(),
                assumptions.aiCostCurrency());
    }
}
