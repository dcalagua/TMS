package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.StopExecutionStatus;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A stop of a tracked shipment, with where it is and how its documents stand - by state, so a map
 * can colour the stop that had the rejection and not every stop of the shipment.
 */
@DeclaredNullability
public record ShipmentTrackingStopView(UUID stopId, int sequence, @Nullable String destinationName,
        @Nullable String address, @Nullable BigDecimal latitude, @Nullable BigDecimal longitude,
        StopExecutionStatus executionStatus, int documentCount, int pendingCount, int deliveredCount, int rejectedCount,
                int notDeliveredCount) {
}
