package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.port.DocumentDeliveryQueriesPort;
import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.planning.domain.TripStop;
import com.ebim.tms.shared.notification.DriverPush;
import com.ebim.tms.shared.notification.DriverPushPublisher;
import com.ebim.tms.shared.security.CompanyScope;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Where planning rings the driver (V88, ADR-039) - one place, so every trigger asks the same question
 * first: <b>can the carrier see this trip?</b> A push that opens to "trip not found" is worse than none,
 * so a trip rings its carrier only once the portal shows it (ADR-044: CONFIRMED, READY_FOR_DISPATCH,
 * IN_TRANSIT or COMPLETED, with or without a warehouse dispatch). Who is rung - the carrier's operators and
 * the trip's assigned driver, never another driver of the carrier - is decided when the push is sent.
 *
 * <p>Everything here runs in the caller's transaction and never fails it: {@link DriverPushPublisher}
 * queues in a savepoint and swallows its own failures.
 *
 * <p>Other modules that need to ring a driver - the en-route re-optimisation, for one - call
 * {@link DriverPushPublisher} directly with {@link DriverPush#stopsResequenced}, or this class when they
 * live in planning.
 */
@Component
public class DriverPushTrigger {

    private final DriverPushPublisher publisher;
    private final DocumentDeliveryQueriesPort portalTrips;

    public DriverPushTrigger(DriverPushPublisher publisher, DocumentDeliveryQueriesPort portalTrips) {
        this.publisher = publisher;
        this.portalTrips = portalTrips;
    }

    /**
     * The trip is visible in the portal (ADR-044: confirmed, a driver assigned, or dispatched by any source):
     * «Nuevo viaje». Rings once per trip, carrier and assigned driver.
     */
    public void tripVisibleToCarrier(CompanyScope scope, Trip trip, OffsetDateTime at) {
        if (visible(scope, trip)) {
            publisher.publish(scope, DriverPush.tripDispatched(trip.carrierId(), trip.driverId(), trip.id(),
                    trip.shipmentNumber(), trip.stops().size(), at));
        }
    }

    /** The office wrote in the trip chat (V82). */
    public void officeMessage(CompanyScope scope, Trip trip, UUID messageId, String body, boolean hasPhoto,
            OffsetDateTime at) {
        if (visible(scope, trip)) {
            publisher.publish(scope, DriverPush.chatMessage(trip.carrierId(), trip.id(), messageId,
                    trip.shipmentNumber(), body, hasPhoto, at));
        }
    }

    /**
     * The order of a visible trip's stops changed. {@code revision} tells this change from the next one
     * (the instant it was applied is enough); the push names the next outstanding stop.
     */
    public void stopsResequenced(CompanyScope scope, Trip trip, String revision, OffsetDateTime at) {
        if (!visible(scope, trip)) {
            return;
        }
        UUID next = trip.stops().stream()
                .filter(stop -> stop.executionStatus() == null || stop.executionStatus().isOutstanding())
                .min(Comparator.comparingInt(TripStop::sequence))
                .map(TripStop::id)
                .orElse(null);
        publisher.publish(scope, DriverPush.stopsResequenced(trip.carrierId(), trip.id(), trip.shipmentNumber(), next,
                revision, at));
    }

    private boolean visible(CompanyScope scope, Trip trip) {
        return trip != null && trip.carrierId() != null
                && portalTrips.carrierTrip(scope.companyId(), trip.carrierId(), trip.id()).isPresent();
    }
}
