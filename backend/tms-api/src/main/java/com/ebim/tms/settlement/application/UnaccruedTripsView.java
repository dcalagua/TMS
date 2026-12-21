package com.ebim.tms.settlement.application;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.settings.AccrualTrigger;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Executed trips with no accrual, and why (V65, ADR-023). Own-fleet trips are not listed: they are
 * not freight payables. {@code truncated} says the list stopped at its cap.
 */
@DeclaredNullability
public record UnaccruedTripsView(LocalDate from, LocalDate to, AccrualTrigger trigger, List<Row> rows,
        boolean truncated) {

    public UnaccruedTripsView {
        rows = List.copyOf(rows);
    }

    @DeclaredNullability
    public record Row(
            UUID tripId,
            String shipmentNumber,
            @Nullable UUID carrierId,
            @Nullable String carrierName,
            OffsetDateTime executedAt,
            UnaccruedReason reason) {
    }
}
