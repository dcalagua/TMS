package com.ebim.tms.planning.application.port;

import com.ebim.tms.planning.domain.ShipmentOutboxEvent;

/**
 * Where shipment outbox events are kept ({@code tms.shipment_outbox_event}). Implemented in {@code
 * infrastructure} over the JPA repository; the method names are the repository's on purpose, so the query
 * each one runs is obvious from the call site.
 */
public interface ShipmentOutboxEventStorePort {

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    ShipmentOutboxEvent saveAndFlush(ShipmentOutboxEvent entity);
}
