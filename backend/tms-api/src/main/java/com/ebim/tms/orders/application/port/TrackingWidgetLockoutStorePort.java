package com.ebim.tms.orders.application.port;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * The per-order widget lockout ({@code tms.tracking_widget_lockout}, V86). Implemented in {@code infrastructure}
 * over JDBC.
 */
public interface TrackingWidgetLockoutStorePort {

    /** Until when the order refuses every widget lookup, if it is locked right now. */
    Optional<OffsetDateTime> lockedUntil(UUID companyId, UUID orderId, OffsetDateTime now);

    /**
     * Counts one wrong value for the order. The count restarts when the current window is older than
     * {@code window}; reaching {@code maxMisses} inside it locks the order for {@code lockFor}.
     *
     * @return the misses now counted in the window
     */
    int recordMiss(UUID companyId, UUID orderId, OffsetDateTime now, Duration window, int maxMisses,
            Duration lockFor);

    /** A right answer clears the count (but never a lock: a locked order is not even checked). */
    void reset(UUID companyId, UUID orderId, OffsetDateTime now);
}
