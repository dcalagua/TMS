package com.ebim.tms.shared.notification;

import com.ebim.tms.shared.security.CompanyScope;

/**
 * The one way a business module rings a carrier's drivers (V89, ADR-039), without depending on
 * {@code com.ebim.tms.notification}. The shape of {@link CustomerNotificationPublisher}, and the same two
 * guarantees:
 *
 * <ul>
 *   <li><b>Inside the caller's transaction.</b> A dispatch that rolls back rings nobody: the row is an
 *       outbox, and the worker sends it - to every live device of the carrier - after the commit.</li>
 *   <li><b>It never fails the caller.</b> The implementation runs in a savepoint and swallows every
 *       failure, so push can never be the reason a chat message, a dispatch or a re-sequence is refused.
 *       Nothing here waits on Firebase.</li>
 * </ul>
 *
 * <p>Idempotent per {@link DriverPush#dedupeKey()} and company. Build the push with the factories of
 * {@link DriverPush} (for example {@link DriverPush#stopsResequenced}) so every caller words it alike.
 */
public interface DriverPushPublisher {

    void publish(CompanyScope scope, DriverPush push);
}
