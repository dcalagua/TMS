package com.ebim.tms.orders.application;

import com.ebim.tms.orders.domain.OrderType;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.time.OffsetDateTime;
import java.util.UUID;

/** An order type as the API shows it (V94, ADR-042). */
@DeclaredNullability
public record OrderTypeView(
        UUID id,
        String code,
        String name,
        String numberPrefix,
        boolean active,
        long version,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {

    public static OrderTypeView from(OrderType type) {
        return new OrderTypeView(type.id(), type.code(), type.name(), type.numberPrefix(), type.active(),
                type.version(), type.createdAt(), type.updatedAt());
    }
}
