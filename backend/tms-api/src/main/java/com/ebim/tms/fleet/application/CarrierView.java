package com.ebim.tms.fleet.application;

import com.ebim.tms.fleet.domain.Carrier;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** API-facing view of a {@link Carrier}, kept separate from the JPA entity (review chain rule). */
@DeclaredNullability
public record CarrierView(
        UUID id,
        String code,
        String businessName,
        String taxIdType,
        String taxIdValue,
        @Nullable String contactName,
        @Nullable String phone,
        @Nullable String email,
        @Nullable String externalReference,
        boolean active,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        @Nullable Integer paymentTermsDays) {

    public static CarrierView from(Carrier carrier) {
        return new CarrierView(carrier.id(), carrier.code(), carrier.businessName(), carrier.taxIdType(),
                carrier.taxIdValue(), carrier.contactName(), carrier.phone(), carrier.email(),
                carrier.externalReference(), carrier.active(), carrier.createdAt(), carrier.updatedAt(),
                carrier.paymentTermsDays());
    }
}
