package com.ebim.tms.rates.application;

import com.ebim.tms.rates.domain.RateCard;
import com.ebim.tms.rates.domain.RateCardScope;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.reference.MasterReference;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * API-facing view of a {@link RateCard}, kept separate from the JPA entity (review chain rule).
 *
 * <p>The four referenced masters are resolved to code and name here rather than left as bare ids,
 * batched by {@code RateCardService} - a list of 50 cards costs four lookups, never 200.
 *
 * @param scopeTargetCode the code of whatever the scope names (the origin, the route), or null for
 *     a {@code CARRIER}-scoped card. Flattened into one pair rather than exposed as two optional
 *     objects, because every screen renders it as one column: "what does this card apply to".
 */
@DeclaredNullability
public record RateCardView(
        UUID id,
        String code,
        String name,
        UUID carrierId,
        @Nullable String carrierCode,
        @Nullable String carrierName,
        RateCardScope scope,
        @Nullable UUID scopeTargetId,
        @Nullable String scopeTargetCode,
        @Nullable String scopeTargetName,
        @Nullable UUID vehicleTypeId,
        @Nullable String vehicleTypeCode,
        @Nullable String vehicleTypeName,
        String currency,
        LocalDate validFrom,
        @Nullable LocalDate validTo,
        @Nullable BigDecimal baseAmount,
        @Nullable BigDecimal amountPerKm,
        @Nullable BigDecimal amountPerKg,
        @Nullable BigDecimal amountPerM3,
        @Nullable BigDecimal amountPerPallet,
        @Nullable BigDecimal minimumAmount,
        // The V39 charges, and the lane's far end.
        @Nullable UUID destinationId,
        @Nullable String destinationCode,
        @Nullable String destinationName,
        @Nullable BigDecimal amountPerStop,
        @Nullable BigDecimal fuelSurchargePercent,
        @Nullable BigDecimal amountPerWaitingHour,
        @Nullable BigDecimal tollAmount,
        @Nullable BigDecimal accessorialAmount,
        @Nullable String accessorialLabel,
        @Nullable BigDecimal maximumAmount,
        /** Per loading metre of deck (V63). */
        @Nullable BigDecimal amountPerLoadingMeter,
        boolean active,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {

    /** Any of the three references may be null - a master that was deactivated still renders its id. */
    public static RateCardView from(RateCard card, MasterReference carrier, MasterReference scopeTarget,
            MasterReference vehicleType) {
        return from(card, carrier, scopeTarget, vehicleType, null);
    }

    /**
     * @param destination the lane's far end, resolved only for {@link RateCardScope#LANE}. A lane
     *     card renders both ends: "Lima" alone does not tell a reader which agreement they are
     *     looking at.
     */
    public static RateCardView from(RateCard card, MasterReference carrier, MasterReference scopeTarget,
            MasterReference vehicleType, MasterReference destination) {
        UUID scopeTargetId = card.scope() == RateCardScope.ROUTE ? card.routeId() : card.originId();
        return new RateCardView(
                card.id(),
                card.code(),
                card.name(),
                card.carrierId(),
                carrier == null ? null : carrier.code(),
                carrier == null ? null : carrier.name(),
                card.scope(),
                scopeTargetId,
                scopeTarget == null ? null : scopeTarget.code(),
                scopeTarget == null ? null : scopeTarget.name(),
                card.vehicleTypeId(),
                vehicleType == null ? null : vehicleType.code(),
                vehicleType == null ? null : vehicleType.name(),
                card.currency(),
                card.validFrom(),
                card.validTo(),
                card.baseAmount(),
                card.amountPerKm(),
                card.amountPerKg(),
                card.amountPerM3(),
                card.amountPerPallet(),
                card.minimumAmount(),
                card.destinationId(),
                destination == null ? null : destination.code(),
                destination == null ? null : destination.name(),
                card.amountPerStop(),
                card.fuelSurchargePercent(),
                card.amountPerWaitingHour(),
                card.tollAmount(),
                card.accessorialAmount(),
                card.accessorialLabel(),
                card.maximumAmount(),
                card.amountPerLoadingMeter(),
                card.active(),
                card.createdAt(),
                card.updatedAt());
    }
}
