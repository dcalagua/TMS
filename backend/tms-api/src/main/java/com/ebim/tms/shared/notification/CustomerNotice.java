package com.ebim.tms.shared.notification;

import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;

/**
 * One fact about one order that may become a message to its customer (V80, ADR-032).
 *
 * <p>Carries what the raising module knows at the moment of the fact and nothing it would have to
 * look up: the order, where it travels (trip and stop), when the customer may expect it, and who is
 * carrying it. The notification module composes the words, finds the recipient and issues the
 * tracking link later, in its worker - the business transaction only queues.
 *
 * @param etaArrivalAt the stop's point estimate (ADR-011), or null. Used for the ETA-moved
 *     threshold; the customer is shown {@code windowFrom}-{@code windowTo}, never the point
 * @param windowFrom start of the arrival window the customer may be shown (see
 *     {@link CustomerDisclosure#arrivalWindow}), or null when there is none
 * @param distinction what makes a repeat of this fact a new message rather than a retry - the stop
 *     for "nearby", the estimate for "ETA moved". Null when the fact happens once per order and trip
 */
public record CustomerNotice(
        CustomerNoticeType type,
        UUID orderId,
        UUID tripId,
        UUID stopId,
        OffsetDateTime occurredAt,
        OffsetDateTime etaArrivalAt,
        OffsetDateTime windowFrom,
        OffsetDateTime windowTo,
        UUID carrierId,
        UUID vehicleId,
        String distinction) {

    public CustomerNotice {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(orderId, "orderId");
        Objects.requireNonNull(occurredAt, "occurredAt");
    }

    /**
     * What makes this one message: {@code TYPE:order:trip[:distinction]}. A dispatch retried after a
     * timeout produces the same key and so the same single row ({@code ON CONFLICT DO NOTHING}).
     */
    public String dedupeKey() {
        StringBuilder key = new StringBuilder(type.name()).append(':').append(orderId);
        if (tripId != null) {
            key.append(':').append(tripId);
        }
        if (distinction != null && !distinction.isBlank()) {
            key.append(':').append(distinction);
        }
        return key.toString();
    }
}
