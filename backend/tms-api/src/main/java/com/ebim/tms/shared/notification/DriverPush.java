package com.ebim.tms.shared.notification;

import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;

/**
 * One fact a carrier's drivers should hear about on their phones (V88, ADR-039), composed where it
 * happens and queued through {@link DriverPushPublisher}.
 *
 * <p>The words are Spanish and final here - the phone shows them as they are, even with the app closed.
 * They carry nothing personal beyond what the driver already sees in the portal: a shipment number, a
 * stop, the office's own chat text. Build one with the factories so every caller of a type words it,
 * and keys it, the same way.
 *
 * @param carrierId whose drivers: the live devices of that carrier's operators and of the trip's assigned
 *     driver (ADR-044), resolved when it is sent
 * @param stopId the stop the push is about, or null when it is the trip's
 * @param dedupeKey what makes it one fact: the same key twice queues once (per company)
 */
public record DriverPush(DriverPushType type, UUID carrierId, UUID tripId, UUID stopId, String title, String body,
        String dedupeKey, OffsetDateTime occurredAt) {

    static final int MAX_TITLE = 120;
    static final int MAX_BODY = 500;
    static final int CHAT_PREVIEW = 140;

    public DriverPush {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(carrierId, "carrierId");
        Objects.requireNonNull(tripId, "tripId");
        Objects.requireNonNull(dedupeKey, "dedupeKey");
        Objects.requireNonNull(occurredAt, "occurredAt");
        title = clip(title, MAX_TITLE);
        body = clip(body, MAX_BODY);
    }

    /** The trip reached the carrier: dispatched, and from now on visible in the portal. */
    public static DriverPush tripDispatched(UUID carrierId, UUID tripId, String shipmentNumber, int stopCount,
            OffsetDateTime occurredAt) {
        return tripDispatched(carrierId, null, tripId, shipmentNumber, stopCount, occurredAt);
    }

    /**
     * «Nuevo viaje» (ADR-044): the trip became visible to the carrier - its plan was confirmed, a driver was
     * assigned, or it was dispatched by any source. The type keeps its V88 name for the app's sake. One per
     * trip, carrier and driver: the dispatch after a confirmation does not ring again, a new driver is told.
     *
     * @param driverId the trip's assigned driver at the moment, or null; part of the fact's identity only -
     *     who is rung is resolved when it is sent (the carrier's operators and the trip's driver then)
     */
    public static DriverPush tripDispatched(UUID carrierId, UUID driverId, UUID tripId, String shipmentNumber,
            int stopCount, OffsetDateTime occurredAt) {
        String stops = stopCount == 1 ? "1 parada" : stopCount + " paradas";
        return new DriverPush(DriverPushType.TRIP_DISPATCHED, carrierId, tripId, null,
                "Nuevo viaje " + label(shipmentNumber),
                "Tienes un viaje asignado con " + stops + ". Ábrelo para ver la ruta.",
                "TRIP_DISPATCHED:" + tripId + ":" + carrierId + (driverId == null ? "" : ":" + driverId),
                occurredAt);
    }

    /** The office wrote in the trip chat. The preview is the office's own text, cut short. */
    public static DriverPush chatMessage(UUID carrierId, UUID tripId, UUID messageId, String shipmentNumber,
            String text, boolean hasPhoto, OffsetDateTime occurredAt) {
        String preview = text == null || text.isBlank()
                ? (hasPhoto ? "Te enviaron una foto." : "Tienes un mensaje nuevo.")
                : clip(text.strip().replaceAll("\\s+", " "), CHAT_PREVIEW);
        return new DriverPush(DriverPushType.CHAT_MESSAGE, carrierId, tripId, null,
                "Mensaje de la oficina · " + label(shipmentNumber), preview,
                "CHAT_MESSAGE:" + messageId, occurredAt);
    }

    /**
     * The office changed the order of the stops of a trip on the road.
     *
     * @param nextStopId the stop the driver should head to now, or null when unknown
     * @param revision what tells this change from the next one on the same trip - the sequence version,
     *     or the instant it was applied
     */
    public static DriverPush stopsResequenced(UUID carrierId, UUID tripId, String shipmentNumber, UUID nextStopId,
            String revision, OffsetDateTime occurredAt) {
        return new DriverPush(DriverPushType.STOPS_RESEQUENCED, carrierId, tripId, nextStopId,
                "Ruta actualizada · " + label(shipmentNumber),
                "La oficina cambió el orden de tus paradas. Revisa cuál es la siguiente.",
                "STOPS_RESEQUENCED:" + tripId + ":" + revision, occurredAt);
    }

    private static String label(String shipmentNumber) {
        return shipmentNumber == null || shipmentNumber.isBlank() ? "" : shipmentNumber.strip();
    }

    private static String clip(String value, int max) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("A push needs a title and a body.");
        }
        String stripped = value.strip();
        return stripped.length() <= max ? stripped : stripped.substring(0, max - 1) + "…";
    }
}
