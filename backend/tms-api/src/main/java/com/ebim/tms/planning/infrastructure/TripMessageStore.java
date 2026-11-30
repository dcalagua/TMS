package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.domain.DriverAppVocabulary.MessageAuthorSide;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * {@code tms.trip_message} (V82). Every statement names the company; the carrier boundary is the
 * caller's ({@code PortalTripService.visibleTrip}) and the V82 RESTRICTIVE policy's, again.
 */
@Repository
public class TripMessageStore {

    /** One stored message, with the author's name for display. */
    public record MessageRow(UUID id, UUID tripId, MessageAuthorSide authorSide, UUID authorAppUserId,
            String authorName, String body, String photoStorageKey, String photoContentType, Long photoSizeBytes,
            OffsetDateTime sentAt, OffsetDateTime readAt, OffsetDateTime createdAt, String idempotencyKey) {
    }

    /** What a new message is made of. */
    public record NewMessage(UUID companyId, UUID tripId, UUID authorAppUserId, MessageAuthorSide authorSide,
            String body, String photoStorageKey, String photoContentType, Long photoSizeBytes, String photoChecksum,
            OffsetDateTime sentAt, String idempotencyKey) {
    }

    /** The office's unread count per trip, for the inbox. */
    public record UnreadRow(UUID tripId, String shipmentNumber, int unreadCount, OffsetDateTime lastMessageAt) {
    }

    /** The newest messages kept per thread read: a trip's chat is a working channel, not an archive. */
    public static final int MAX_THREAD = 500;

    private static final String COLUMNS = """
            SELECT m.id, m.trip_id, m.author_side, m.author_app_user_id, u.full_name AS author_name, m.body,
                   m.photo_storage_key, m.photo_content_type, m.photo_size_bytes, m.sent_at, m.read_at,
                   m.created_at, m.idempotency_key
              FROM tms.trip_message m
              LEFT JOIN tms.app_user u ON u.id = m.author_app_user_id
            """;

    private final JdbcClient jdbc;

    public TripMessageStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<MessageRow> thread(UUID companyId, UUID tripId) {
        return jdbc.sql("SELECT * FROM (" + COLUMNS + """
                 WHERE m.company_id = :companyId AND m.trip_id = :tripId
                 ORDER BY m.sent_at DESC, m.created_at DESC
                 LIMIT :limit) newest
                 ORDER BY sent_at, created_at
                """)
                .param("companyId", companyId).param("tripId", tripId).param("limit", MAX_THREAD)
                .query(TripMessageStore::row)
                .list();
    }

    public Optional<MessageRow> find(UUID companyId, UUID tripId, UUID messageId) {
        return jdbc.sql(COLUMNS + " WHERE m.company_id = :companyId AND m.trip_id = :tripId AND m.id = :id")
                .param("companyId", companyId).param("tripId", tripId).param("id", messageId)
                .query(TripMessageStore::row)
                .optional();
    }

    public Optional<MessageRow> findByKey(UUID companyId, UUID authorAppUserId, String idempotencyKey) {
        return jdbc.sql(COLUMNS + """
                 WHERE m.company_id = :companyId AND m.author_app_user_id = :author
                   AND m.idempotency_key = :key
                """)
                .param("companyId", companyId).param("author", authorAppUserId).param("key", idempotencyKey)
                .query(TripMessageStore::row)
                .optional();
    }

    public UUID insert(NewMessage message) {
        return jdbc.sql("""
                INSERT INTO tms.trip_message (company_id, trip_id, author_app_user_id, author_side, body,
                    photo_storage_key, photo_content_type, photo_size_bytes, photo_checksum, sent_at, idempotency_key)
                VALUES (:companyId, :tripId, :author, :side, :body, :photoKey, :photoType, :photoSize, :photoChecksum,
                    :sentAt, :key)
                RETURNING id
                """)
                .param("companyId", message.companyId()).param("tripId", message.tripId())
                .param("author", message.authorAppUserId()).param("side", message.authorSide().name())
                .param("body", message.body()).param("photoKey", message.photoStorageKey())
                .param("photoType", message.photoContentType()).param("photoSize", message.photoSizeBytes())
                .param("photoChecksum", message.photoChecksum()).param("sentAt", message.sentAt())
                .param("key", message.idempotencyKey())
                .query(UUID.class)
                .single();
    }

    /** The oldest message written by {@code side} on this trip that the other side has not read. */
    public Optional<UUID> firstUnread(UUID companyId, UUID tripId, MessageAuthorSide side) {
        return jdbc.sql("""
                SELECT id FROM tms.trip_message
                 WHERE company_id = :companyId AND trip_id = :tripId AND author_side = :side AND read_at IS NULL
                 ORDER BY created_at, id
                 LIMIT 1
                """)
                .param("companyId", companyId).param("tripId", tripId).param("side", side.name())
                .query(UUID.class)
                .optional();
    }

    /** Marks every unread message written by {@code side} as read now. Returns how many. */
    public int markRead(UUID companyId, UUID tripId, MessageAuthorSide side, OffsetDateTime readAt) {
        return jdbc.sql("""
                UPDATE tms.trip_message SET read_at = :readAt
                 WHERE company_id = :companyId AND trip_id = :tripId AND author_side = :side AND read_at IS NULL
                """)
                .param("readAt", readAt).param("companyId", companyId).param("tripId", tripId)
                .param("side", side.name())
                .update();
    }

    /** Trips with carrier messages nobody in the office has read, newest first. */
    public List<UnreadRow> unreadForOffice(UUID companyId, int limit) {
        return jdbc.sql("""
                SELECT m.trip_id, t.shipment_number, count(*) AS unread, max(m.sent_at) AS last_at
                  FROM tms.trip_message m
                  JOIN tms.trip t ON t.id = m.trip_id AND t.company_id = m.company_id
                 WHERE m.company_id = :companyId AND m.author_side = 'CARRIER' AND m.read_at IS NULL
                 GROUP BY m.trip_id, t.shipment_number
                 ORDER BY last_at DESC
                 LIMIT :limit
                """)
                .param("companyId", companyId).param("limit", limit)
                .query((rs, row) -> new UnreadRow(rs.getObject("trip_id", UUID.class), rs.getString("shipment_number"),
                        rs.getInt("unread"), rs.getObject("last_at", OffsetDateTime.class)))
                .list();
    }

    private static MessageRow row(ResultSet rs, int row) throws SQLException {
        long size = rs.getLong("photo_size_bytes");
        Long photoSize = rs.wasNull() ? null : size;
        return new MessageRow(rs.getObject("id", UUID.class), rs.getObject("trip_id", UUID.class),
                MessageAuthorSide.valueOf(rs.getString("author_side")), rs.getObject("author_app_user_id", UUID.class),
                rs.getString("author_name"), rs.getString("body"), rs.getString("photo_storage_key"),
                rs.getString("photo_content_type"), photoSize, rs.getObject("sent_at", OffsetDateTime.class),
                rs.getObject("read_at", OffsetDateTime.class), rs.getObject("created_at", OffsetDateTime.class),
                rs.getString("idempotency_key"));
    }
}
