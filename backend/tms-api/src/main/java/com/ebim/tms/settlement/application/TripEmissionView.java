package com.ebim.tms.settlement.application;

import com.ebim.tms.settlement.domain.EmissionCalculator;
import com.ebim.tms.settlement.domain.UnallocatedReason;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.reference.FuelType;
import com.ebim.tms.shared.settings.CostAllocationBasis;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One trip's carbon footprint and its split between the orders it carried (migration V73).
 *
 * @param status        why there is or is not a figure; anything but CALCULATED means "sin datos"
 * @param kgCo2e        null unless calculated - never a zero standing in for "unknown"
 * @param distanceKm    the trip workspace's own distance (V38), with its provenance below
 * @param estimated     any leg came from the local estimator: the footprint is an estimate too
 * @param basis         the company's cost-allocation basis (V68), the one the split used
 * @param gramsPerTonneKm intensity over the kilograms carried; null without a figure or a weight
 */
@DeclaredNullability
public record TripEmissionView(
        UUID tripId,
        String shipmentNumber,
        EmissionCalculator.Status status,
        @Nullable BigDecimal kgCo2e,
        @Nullable BigDecimal distanceKm,
        boolean estimated,
        int unmeasurableLegs,
        @Nullable String provider,
        @Nullable String vehiclePlate,
        @Nullable UUID vehicleTypeId,
        @Nullable String vehicleTypeCode,
        @Nullable String vehicleTypeName,
        @Nullable FuelType fuelType,
        @Nullable BigDecimal factorKgCo2ePerKm,
        CostAllocationBasis basis,
        BigDecimal weightKg,
        @Nullable BigDecimal gramsPerTonneKm,
        int unallocatedOrderCount,
        @Nullable UnallocatedReason unallocatedReason,
        List<OrderEmission> orders) {

    /**
     * @param kgCo2e null when the order could not be measured on the basis (or the trip has no figure)
     */
    @DeclaredNullability
    public record OrderEmission(
            UUID assignmentId,
            UUID orderId,
            String orderNumber,
            @Nullable String customerLabel,
            @Nullable UUID destinationId,
            @Nullable String destinationLabel,
            @Nullable BigDecimal basisQuantity,
            @Nullable BigDecimal share,
            @Nullable BigDecimal kgCo2e) {
    }
}
