package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.StopExecutionStatus;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A stop of a portal trip with the documents delivered there. A final entry with a null
 * {@code stopId} holds documents whose orders matched no stop. The coordinates let the carrier open
 * navigation (ADR-019); null where the destination has none.
 *
 * <p>Since V70 a stop also carries its execution - where the vehicle is in it, and which moves the
 * stop's own transition table allows next (the portal offers arrive, start service, complete and
 * fail; skipping is the office's decision) - and the orders delivered there, each with the result
 * recorded for it. All execution fields are null on the trailing group without a stop.
 *
 * <p>Since V75 it also carries who receives at the destination, their phone and what the driver
 * must know on arrival, as the office set them on the location. Null when not set.
 *
 * <p>Since V98 (ADR-046) it carries the collection tasks to collect there - debts without a delivery -
 * when the company switched them on; an empty list otherwise.
 */
@DeclaredNullability
public record PortalStopView(@Nullable UUID stopId, @Nullable Integer sequence, @Nullable String destinationName,
        @Nullable String address, @Nullable String contactName, @Nullable String contactPhone,
        @Nullable String deliveryInstructions, @Nullable BigDecimal latitude, @Nullable BigDecimal longitude,
        List<PortalDocumentView> documents, @Nullable StopExecutionStatus executionStatus,
        @Nullable Set<StopExecutionStatus> allowedExecutionTransitions, @Nullable OffsetDateTime actualArrivalAt,
        @Nullable OffsetDateTime serviceStartedAt, @Nullable OffsetDateTime actualDepartureAt,
        List<PortalStopOrderView> orders, List<PortalStopOrderView.PortalCollectionTaskView> collectionTasks) {

    /** A stop without collection tasks (V98: the company switch off, or none assigned here). */
    public PortalStopView(UUID stopId, Integer sequence, String destinationName, String address,
            String contactName, String contactPhone, String deliveryInstructions,
            BigDecimal latitude, BigDecimal longitude, List<PortalDocumentView> documents,
            StopExecutionStatus executionStatus, Set<StopExecutionStatus> allowedExecutionTransitions,
            OffsetDateTime actualArrivalAt, OffsetDateTime serviceStartedAt, OffsetDateTime actualDepartureAt,
            List<PortalStopOrderView> orders) {
        this(stopId, sequence, destinationName, address, contactName, contactPhone, deliveryInstructions, latitude,
                longitude, documents, executionStatus, allowedExecutionTransitions, actualArrivalAt, serviceStartedAt,
                actualDepartureAt, orders, List.of());
    }
}
