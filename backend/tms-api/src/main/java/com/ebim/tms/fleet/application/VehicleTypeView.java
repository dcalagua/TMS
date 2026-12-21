package com.ebim.tms.fleet.application;

import com.ebim.tms.fleet.domain.VehicleBodyType;
import com.ebim.tms.fleet.domain.VehicleType;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.reference.FuelType;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** API-facing view of a {@link VehicleType}, kept separate from the JPA entity (review chain rule). */
@DeclaredNullability
public record VehicleTypeView(
        UUID id,
        String code,
        String name,
        BigDecimal maxWeightKg,
        BigDecimal maxVolumeM3,
        int maxPallets,
        @Nullable BigDecimal lengthM,
        @Nullable BigDecimal widthM,
        @Nullable BigDecimal heightM,
        @Nullable VehicleBodyType bodyType,
        boolean temperatureControlled,
        @Nullable BigDecimal minTemperatureCelsius,
        @Nullable BigDecimal maxTemperatureCelsius,
        @Nullable Integer axles,
        boolean active,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        @Nullable BigDecimal loadFloorFillFactor,
        @Nullable FuelType fuelType,
        @Nullable BigDecimal emissionFactorKgCo2ePerKm) {

    public static VehicleTypeView from(VehicleType type) {
        return new VehicleTypeView(type.id(), type.code(), type.name(), type.maxWeightKg(), type.maxVolumeM3(),
                type.maxPallets(), type.lengthM(), type.widthM(), type.heightM(), type.bodyType(),
                type.temperatureControlled(), type.minTemperatureCelsius(), type.maxTemperatureCelsius(),
                type.axles(), type.active(), type.createdAt(), type.updatedAt(), type.loadFloorFillFactor(),
                type.fuelType(), type.emissionFactorKgCo2ePerKm());
    }
}
