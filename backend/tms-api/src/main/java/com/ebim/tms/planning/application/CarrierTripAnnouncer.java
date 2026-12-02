package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.ShipmentEventType;
import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.shared.security.CompanyScope;
import java.time.OffsetDateTime;
import org.springframework.stereotype.Component;

/**
 * What a carrier and its driver learn when a trip's plan becomes binding or the trip leaves (ADR-044).
 *
 * <p>Before ADR-044 a trip reached the carrier portal only when a warehouse dispatch arrived for it, so
 * {@code ExternalDispatchService} materialised the document tracking rows and rang the phones. A trip is
 * now visible from the moment it is {@code CONFIRMED}, whoever dispatches it - the office, the driver, or a
 * warehouse/ERP - so the same two things happen on the facts that make or keep it visible, from the one
 * place every such fact passes through ({@link ShipmentEventPublisher}):
 *
 * <ul>
 *   <li>{@code SHIPMENT_CONFIRMED}, {@code SHIPMENT_DISPATCHED} and {@code SHIPMENT_CHANGED} (a new driver,
 *       an urgent order): the document rows of the trip's orders are materialised (idempotent);</li>
 *   <li>and «Nuevo viaje» rings the carrier's operators and the assigned driver, once per trip, carrier and
 *       driver ({@link DriverPushTrigger#tripVisibleToCarrier}): a confirmation rings, the dispatch that
 *       follows does not ring again, and a new driver is told.</li>
 * </ul>
 *
 * <p>Both run in the caller's transaction. The push never fails it (its publisher swallows its own
 * failures in a savepoint); the materialisation is an ordinary write of the same transaction, as it has
 * always been on the warehouse path.
 */
@Component
public class CarrierTripAnnouncer {

    private final DocumentDeliveryTracker documentDeliveries;
    private final DriverPushTrigger driverPush;

    public CarrierTripAnnouncer(DocumentDeliveryTracker documentDeliveries, DriverPushTrigger driverPush) {
        this.documentDeliveries = documentDeliveries;
        this.driverPush = driverPush;
    }

    /** Called by {@link ShipmentEventPublisher} after the fact is recorded; ignores every other event type. */
    public void published(CompanyScope scope, Trip trip, ShipmentEventType eventType, OffsetDateTime occurredAt) {
        if (trip == null || trip.carrierId() == null) {
            return;
        }
        switch (eventType) {
            case SHIPMENT_CONFIRMED, SHIPMENT_DISPATCHED, SHIPMENT_CHANGED -> {
                documentDeliveries.trackTrip(scope, trip.id());
                driverPush.tripVisibleToCarrier(scope, trip, occurredAt);
            }
            default -> {
                // Ready, completed, cancelled, tenders and stop facts change nothing the carrier is told here.
            }
        }
    }
}
