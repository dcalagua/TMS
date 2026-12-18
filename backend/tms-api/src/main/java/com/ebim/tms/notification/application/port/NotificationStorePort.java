package com.ebim.tms.notification.application.port;

import com.ebim.tms.notification.domain.Notification;
import com.ebim.tms.shared.notification.NotificationType;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where in-app notifications are kept ({@code tms.notification}). Implemented in {@code infrastructure}
 * over the JPA repository; the method names are the repository's on purpose, so the query each one runs is
 * obvious from the call site.
 */
public interface NotificationStorePort {

    /**
     * Raises one alert, or leaves the existing one exactly as it is.
     *
     * <p><b>Native, and native on purpose.</b> The alternative - read by dedupe key, insert if
     * absent - races between two application instances, and the loser takes a unique violation
     * <em>inside the business transaction that raised the alert</em>. In PostgreSQL a constraint
     * violation aborts the whole transaction, so that shape would let a duplicate bell entry fail a
     * driver assignment or a delivery record. {@code ON CONFLICT DO NOTHING} resolves it inside the
     * statement instead, which is what makes {@code NotificationPublisher.raise}'s "never fails the
     * caller" contract true rather than merely intended.
     *
     * <p>{@code DO NOTHING} and not {@code DO UPDATE}: re-raising must not un-read an alert somebody
     * has already acknowledged, and must not move its {@code occurred_at} to the second time
     * somebody happened to touch the row.
     *
     * <p>The text parameters are cast explicitly. Every one of them can legitimately be null, and
     * PostgreSQL cannot infer the type of a bare null parameter in an {@code INSERT ... VALUES}
     * whose target it has not yet resolved.
     *
     * @return 1 when the alert was new, 0 when it was already on the board
     */
    int insertIfAbsent(UUID companyId, String type, String severity, String entityType, UUID entityId,
            String entityLabel, String messageArgs, String dedupeKey, OffsetDateTime occurredAt);

    Optional<Notification> findByCompanyIdAndDedupeKey(UUID companyId, String dedupeKey);

    Optional<Notification> findByIdAndCompanyId(UUID id, UUID companyId);

    long countByCompanyIdAndTypeInAndReadAtIsNull(UUID companyId, Collection<NotificationType> types);

    /**
     * Acknowledges every alert the caller is entitled to see in one statement.
     *
     * <p>A bulk {@code UPDATE} rather than a loop over loaded entities: "mark all read" on a desk
     * that has not been looked at since Friday is hundreds of rows, and the alternative is hundreds
     * of round trips to set one column. Restricted to {@code type IN (:types)} for the reason the
     * feed is - a caller must not be able to clear a badge over alerts they were never shown.
     *
     * <p>{@code read_at IS NULL} in the predicate keeps it idempotent and keeps the first reader's
     * credit, exactly as {@code Notification.markRead} does on the single-row path.
     *
     * @return how many were still unread
     */
    int markAllRead(UUID companyId, Collection<NotificationType> types, OffsetDateTime readAt, UUID readBy);

    Notification save(Notification entity);

    /** The newest {@code limit} notifications of these types, newest first. */
    List<Notification> findByCompanyIdAndTypeInOrderByOccurredAtDescCreatedAtDesc(UUID companyId,
            Collection<NotificationType> types, int limit);
}
