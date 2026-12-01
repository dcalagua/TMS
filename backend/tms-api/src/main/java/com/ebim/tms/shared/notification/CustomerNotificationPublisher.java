package com.ebim.tms.shared.notification;

import com.ebim.tms.shared.security.CompanyScope;
import java.util.List;

/**
 * The one way a business module queues a message to a final customer (V80, ADR-032), without
 * depending on {@code com.ebim.tms.notification}. The shape of {@link NotificationPublisher}, and
 * the same two guarantees, kept harder here because a customer message is even more of a
 * by-product than a bell entry:
 *
 * <ul>
 *   <li><b>Inside the caller's transaction.</b> A dispatch that rolls back queues no «Tu pedido
 *       salió». The rows are an outbox; the worker sends them after the commit.</li>
 *   <li><b>It never fails the caller.</b> The implementation runs in a savepoint and swallows every
 *       failure, so a missing policy, a constraint or a bug in this feature can never be the reason
 *       a delivery or a dispatch is refused.</li>
 * </ul>
 *
 * <p>Idempotent per {@link CustomerNotice#dedupeKey()} and company. A notice whose policy is off is
 * dropped here, before anything is written.
 */
public interface CustomerNotificationPublisher {

    void publish(CompanyScope scope, List<CustomerNotice> notices);
}
