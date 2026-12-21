package com.ebim.tms.planning.application;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One carrier's line of the monitor's totals. A null carrier is the own fleet. */
@DeclaredNullability
public record CarrierDocumentTotalsView(@Nullable UUID carrierId, @Nullable String carrierName, long total,
        long pending, long delivered, long rejected, long notDelivered, long awaitingReturn) {
}
