package com.ebim.tms.planning.application.port;

import com.ebim.tms.planning.domain.TransportEvent;
import java.util.List;
import java.util.UUID;

/**
 * Where transport events are kept ({@code tms.transport_event}). Implemented in {@code infrastructure}
 * over the JPA repository; the method names are the repository's on purpose, so the query each one runs is
 * obvious from the call site.
 */
public interface TransportEventStorePort {

    /**
     * One shipment's day in order.
     *
     * <p>Ordered by {@code eventTime} and then by {@code recordedAt}: the timeline a dispatcher
     * reads is the one the fleet lived, and the tie-break matters because two facts backdated to
     * the same minute must still appear in the order they were reported rather than in whatever
     * order the database returns them.
     */
    List<TransportEvent> findByCompanyIdAndTripIdOrderByEventTimeAscRecordedAtAsc(UUID companyId, UUID tripId);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    TransportEvent saveAndFlush(TransportEvent entity);
}
