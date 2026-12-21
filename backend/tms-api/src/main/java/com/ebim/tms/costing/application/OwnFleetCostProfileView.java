package com.ebim.tms.costing.application;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A configured profile as the API returns it (V48, JOB 22).
 *
 * @param state what the screen shows as a chip - see {@link OwnFleetProfileState}
 */
@DeclaredNullability
public record OwnFleetCostProfileView(
        UUID id,
        @Nullable UUID vehicleId,
        @Nullable String vehicleLabel,
        @Nullable UUID vehicleTypeId,
        @Nullable String vehicleTypeLabel,
        String currency,
        LocalDate effectiveFrom,
        @Nullable LocalDate effectiveTo,
        boolean active,
        OwnFleetProfileState state,
        @Nullable BigDecimal fixedTripAmount,
        @Nullable BigDecimal fuelPerKm,
        @Nullable BigDecimal driverPerHour,
        @Nullable BigDecimal vehiclePerHour,
        @Nullable BigDecimal maintenancePerKm,
        @Nullable BigDecimal depreciationPerKm,
        @Nullable BigDecimal tollAmount,
        boolean needsDistance,
        boolean needsDuty,
        @Nullable String notes) {
}
