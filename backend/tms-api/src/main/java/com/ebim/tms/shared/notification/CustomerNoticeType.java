package com.ebim.tms.shared.notification;

/**
 * The lifecycle facts that may tell the final customer something (V80, ADR-032).
 *
 * <p>Each is raised by planning in the transaction of the fact itself and becomes a message only if
 * the company switched the matching policy on. The names are the database values of
 * {@code tms.customer_notification.event_type} and {@code tms.customer_notification_policy.event_type}.
 */
public enum CustomerNoticeType {

    /** The shipment carrying the order left: «Tu pedido salió», with the arrival window. */
    TRIP_DISPATCHED,

    /** The stop's estimate moved by more than the policy's threshold since the customer was last told. */
    ETA_UPDATED,

    /** The stop before this one was resolved: the vehicle is on its way to this customer next. */
    DRIVER_NEARBY,

    /** The vehicle reported its arrival at the customer's stop. */
    DRIVER_ARRIVED,

    /** Delivered in full - with the survey invitation. */
    DELIVERED,

    /** Delivered in part. */
    PARTIALLY_DELIVERED,

    /** Rejected, failed or not attempted. */
    DELIVERY_FAILED
}
