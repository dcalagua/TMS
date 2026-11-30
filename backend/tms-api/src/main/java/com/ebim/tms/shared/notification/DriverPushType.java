package com.ebim.tms.shared.notification;

/**
 * Why a driver's phone rang (V89, ADR-039). Mirrored by {@code ck_driver_push_event}, and sent to the
 * app as {@code data.type} so it opens the right screen.
 */
public enum DriverPushType {

    /** A trip of the driver's carrier was dispatched: it is now in the portal. */
    TRIP_DISPATCHED,

    /** The office wrote in the trip chat (V82). */
    CHAT_MESSAGE,

    /** The office changed the order of the stops of a trip on the road. */
    STOPS_RESEQUENCED
}
