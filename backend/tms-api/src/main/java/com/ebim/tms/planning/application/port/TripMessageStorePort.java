package com.ebim.tms.planning.application.port;

import com.ebim.tms.planning.domain.DriverAppVocabulary.MessageAuthorSide;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Where trip chat messages are kept. Implemented in {@code infrastructure} over JDBC. */
public interface TripMessageStorePort {

    /** One stored message, with the author's name for display. */
    record MessageRow(UUID id, UUID tripId, MessageAuthorSide authorSide, UUID authorAppUserId,
            String authorName, String body, String photoStorageKey, String photoContentType, Long photoSizeBytes,
            OffsetDateTime sentAt, OffsetDateTime readAt, OffsetDateTime createdAt, String idempotencyKey) {
    }

    /** What a new message is made of. */
    record NewMessage(UUID companyId, UUID tripId, UUID authorAppUserId, MessageAuthorSide authorSide,
            String body, String photoStorageKey, String photoContentType, Long photoSizeBytes, String photoChecksum,
            OffsetDateTime sentAt, String idempotencyKey) {
    }

    /** The office's unread count per trip, for the inbox. */
    record UnreadRow(UUID tripId, String shipmentNumber, int unreadCount, OffsetDateTime lastMessageAt) {
    }

    Optional<MessageRow> find(UUID companyId, UUID tripId, UUID messageId);

    Optional<MessageRow> findByKey(UUID companyId, UUID authorAppUserId, String idempotencyKey);

    /** The oldest message written by {@code side} on this trip that the other side has not read. */
    Optional<UUID> firstUnread(UUID companyId, UUID tripId, MessageAuthorSide side);

    UUID insert(NewMessage message);

    /** Marks every unread message written by {@code side} as read now. Returns how many. */
    int markRead(UUID companyId, UUID tripId, MessageAuthorSide side, OffsetDateTime readAt);

    List<MessageRow> thread(UUID companyId, UUID tripId);

    /** Trips with carrier messages nobody in the office has read, newest first. */
    List<UnreadRow> unreadForOffice(UUID companyId, int limit);
}
