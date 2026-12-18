package com.ebim.tms.notification.infrastructure;

import com.ebim.tms.notification.application.port.NotificationStorePort;
import com.ebim.tms.notification.domain.Notification;
import com.ebim.tms.shared.notification.NotificationType;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

/** {@link NotificationStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class NotificationStoreAdapter implements NotificationStorePort {

    private final NotificationRepository notifications;

    public NotificationStoreAdapter(NotificationRepository notifications) {
        this.notifications = notifications;
    }

    @Override
    public int insertIfAbsent(UUID companyId, String type, String severity, String entityType, UUID entityId,
            String entityLabel, String messageArgs, String dedupeKey, OffsetDateTime occurredAt) {
        return notifications.insertIfAbsent(companyId, type, severity, entityType, entityId, entityLabel, messageArgs,
                dedupeKey, occurredAt);
    }

    @Override
    public Optional<Notification> findByCompanyIdAndDedupeKey(UUID companyId, String dedupeKey) {
        return notifications.findByCompanyIdAndDedupeKey(companyId, dedupeKey);
    }

    @Override
    public Optional<Notification> findByIdAndCompanyId(UUID id, UUID companyId) {
        return notifications.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public long countByCompanyIdAndTypeInAndReadAtIsNull(UUID companyId, Collection<NotificationType> types) {
        return notifications.countByCompanyIdAndTypeInAndReadAtIsNull(companyId, types);
    }

    @Override
    public int markAllRead(UUID companyId, Collection<NotificationType> types, OffsetDateTime readAt, UUID readBy) {
        return notifications.markAllRead(companyId, types, readAt, readBy);
    }

    @Override
    public Notification save(Notification entity) {
        return notifications.save(entity);
    }

    @Override
    public List<Notification> findByCompanyIdAndTypeInOrderByOccurredAtDescCreatedAtDesc(UUID companyId,
            Collection<NotificationType> types, int limit) {
        return notifications.findByCompanyIdAndTypeInOrderByOccurredAtDescCreatedAtDesc(companyId, types,
                PageRequest.of(0, limit));
    }
}
