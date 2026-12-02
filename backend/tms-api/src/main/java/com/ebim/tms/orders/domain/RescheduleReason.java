package com.ebim.tms.orders.domain;

/**
 * Why an order got a new service date («Reprogramar»), or why a redelivery order was created
 * («Reeditar») - migration V95, ADR-043. Mirrors {@code ck_order_reschedule_reason_code} and
 * {@code ck_transport_order_redelivery_reason_code}.
 *
 * <p>A closed catalogue, so «Reprogramado» can be counted by cause; {@link #OTHER} needs a note.
 */
public enum RescheduleReason {
    /** The customer asked for another day. */
    CUSTOMER_REQUEST,
    /** Nobody was there to receive the goods. */
    CUSTOMER_ABSENT,
    /** The goods are not available to load. */
    NO_STOCK,
    /** The address is wrong, unreachable or incomplete. */
    ADDRESS_ISSUE,
    /** No vehicle or no room for it that day. */
    NO_CAPACITY,
    /** The customer's credit is on hold. */
    CREDIT_HOLD,
    /** Weather, a closed road, a strike. */
    WEATHER_OR_ROAD,
    /** Anything else - say what in the note. */
    OTHER;

    public boolean requiresNote() {
        return this == OTHER;
    }
}
