package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.port.TripMessageStorePort;
import com.ebim.tms.planning.application.port.TripMessageStorePort.MessageRow;
import com.ebim.tms.planning.application.port.TripMessageStorePort.NewMessage;
import com.ebim.tms.planning.application.port.TripStorePort;
import com.ebim.tms.planning.domain.DocumentEvidenceType;
import com.ebim.tms.planning.domain.DriverAppVocabulary.MessageAuthorSide;
import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.shared.api.IdempotencyConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.storage.StoredObjectContent;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The trip chat between the carrier and the office (migration V82, ADR-018 addendum).
 *
 * <p><b>The carrier side</b> reaches a trip only through {@link PortalTripService#visibleTrip} - the
 * same 404 for "not yours" and "does not exist" - and the V82 RESTRICTIVE policy narrows the statements
 * again. A message carries its own {@code Idempotency-Key} (unique per company, author and key), so the
 * phone's offline queue can resend it and nothing is written twice; the same key on another trip is a
 * 409.
 *
 * <p><b>The office side</b> is any non-carrier member with {@code planning.trip:read} (to read) or
 * {@code planning.trip:execute} (to write). A carrier message raises
 * {@code TRIP_MESSAGE_RECEIVED}, once per unread burst; the office opening the chat marks the burst read
 * and resolves that alert.
 *
 * <p>No Realtime (deferred by decision): both sides poll the thread.
 */
@Service
public class TripMessageService {

    static final int MAX_BODY = 1000;
    static final int MAX_KEY = 128;
    static final int MAX_UNREAD_TRIPS = 50;

    /** One message as either side reads it. {@code mine}: written by the caller. */
    @DeclaredNullability
    public record TripMessageView(UUID id, MessageAuthorSide authorSide, @Nullable String authorName,
            @Nullable String body, boolean hasPhoto, OffsetDateTime sentAt, @Nullable OffsetDateTime readAt,
            boolean mine) {
    }

    /** A trip's chat, oldest first, with how many of the other side's messages the caller has not read. */
    @DeclaredNullability
    public record TripMessageThreadView(UUID tripId, String shipmentNumber, List<TripMessageView> messages,
            int unreadCount, boolean photosEnabled) {
    }

    /** The office's inbox line for one trip. */
    @DeclaredNullability
    public record UnreadTripView(UUID tripId, String shipmentNumber, int unreadCount, OffsetDateTime lastMessageAt) {
    }

    /** What a person sends: text, a photo, or both. {@code sentAt} is the phone's time of «Enviar». */
    public record SendCommand(String body, OffsetDateTime sentAt, EvidenceUpload photo) {
    }

    private final PortalTripService portal;
    private final TripStorePort trips;
    private final TripMessageStorePort messages;
    private final DocumentEvidenceStore evidence;
    private final TripAlertPublisher alerts;
    private final AuditActorProvider actors;
    private final Clock clock;
    /** V88 (ADR-039): an office message rings the carrier's phones. */
    private final DriverPushTrigger driverPush;

    @SuppressWarnings("java:S107")
    public TripMessageService(PortalTripService portal, TripStorePort trips, TripMessageStorePort messages,
            DocumentEvidenceStore evidence, TripAlertPublisher alerts, AuditActorProvider actors, Clock clock,
            DriverPushTrigger driverPush) {
        this.driverPush = driverPush;
        this.portal = portal;
        this.trips = trips;
        this.messages = messages;
        this.evidence = evidence;
        this.alerts = alerts;
        this.actors = actors;
        this.clock = clock;
    }

    // --- carrier (portal) ------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public TripMessageThreadView portalThread(CompanyScope scope, UUID tripId) {
        portal.visibleTrip(scope, tripId);
        return thread(scope, requireTrip(scope, tripId), MessageAuthorSide.CARRIER);
    }

    @Transactional
    public TripMessageThreadView portalSend(CompanyScope scope, UUID tripId, String idempotencyKey,
            SendCommand command) {
        PortalTripService.requireCarrier(scope);
        portal.visibleTrip(scope, tripId);
        return send(scope, tripId, idempotencyKey, command, MessageAuthorSide.CARRIER);
    }

    /** The carrier opened the chat: the office's messages are read. */
    @Transactional
    public TripMessageThreadView portalMarkRead(CompanyScope scope, UUID tripId) {
        portal.visibleTrip(scope, tripId);
        Trip trip = requireTrip(scope, tripId);
        messages.markRead(scope.companyId(), tripId, MessageAuthorSide.OFFICE, OffsetDateTime.now(clock));
        return thread(scope, trip, MessageAuthorSide.CARRIER);
    }

    @Transactional(readOnly = true)
    public DeliveryEvidenceDownload portalPhoto(CompanyScope scope, UUID tripId, UUID messageId) {
        portal.visibleTrip(scope, tripId);
        return photo(scope, tripId, messageId);
    }

    // --- office ----------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public TripMessageThreadView officeThread(CompanyScope scope, UUID tripId) {
        requireOffice(scope);
        return thread(scope, requireTrip(scope, tripId), MessageAuthorSide.OFFICE);
    }

    @Transactional
    public TripMessageThreadView officeSend(CompanyScope scope, UUID tripId, String idempotencyKey,
            SendCommand command) {
        requireOffice(scope);
        String key = idempotencyKey == null || idempotencyKey.isBlank() ? UUID.randomUUID().toString() : idempotencyKey;
        return send(scope, tripId, key, command, MessageAuthorSide.OFFICE);
    }

    /**
     * A message the office sends because of something it just did to the trip (ADR-037: the stops were
     * reordered, an urgent stop was added). Written as the person who did it, on the OFFICE side, so the
     * driver reads it in the chat like any other and its unread badge lights up. Idempotent by
     * {@code idempotencyKey}; a body longer than a message may be is cut, never refused - the change it
     * describes has already been made.
     */
    @Transactional
    public void officeNotice(CompanyScope scope, UUID tripId, String idempotencyKey, String body) {
        requireOffice(scope);
        String text = body.length() <= MAX_BODY ? body : body.substring(0, MAX_BODY - 1) + "…";
        send(scope, tripId, idempotencyKey, new SendCommand(text, null, null), MessageAuthorSide.OFFICE);
    }

    /**
     * A message the driver's app sends because of something the driver just did to the trip (ADR-045: the
     * pending stops were reordered, or a new order was proposed). Written as the driver, on the CARRIER
     * side, so the office reads it in the chat, its unread badge lights up and the bell rings - exactly as
     * a message the driver typed. Idempotent by {@code idempotencyKey}; a long body is cut, never refused.
     */
    @Transactional
    public void carrierNotice(CompanyScope scope, UUID tripId, String idempotencyKey, String body) {
        PortalTripService.requireCarrier(scope);
        String text = body.length() <= MAX_BODY ? body : body.substring(0, MAX_BODY - 1) + "…";
        send(scope, tripId, idempotencyKey, new SendCommand(text, null, null), MessageAuthorSide.CARRIER);
    }

    /** Somebody in the office opened the chat: the carrier's messages are read and the bell is answered. */
    @Transactional
    public TripMessageThreadView officeMarkRead(CompanyScope scope, UUID tripId) {
        requireOffice(scope);
        Trip trip = requireTrip(scope, tripId);
        OffsetDateTime now = OffsetDateTime.now(clock);
        messages.firstUnread(scope.companyId(), tripId, MessageAuthorSide.CARRIER).ifPresent(first -> {
            messages.markRead(scope.companyId(), tripId, MessageAuthorSide.CARRIER, now);
            alerts.messagesRead(scope, trip, first, now);
        });
        return thread(scope, trip, MessageAuthorSide.OFFICE);
    }

    @Transactional(readOnly = true)
    public DeliveryEvidenceDownload officePhoto(CompanyScope scope, UUID tripId, UUID messageId) {
        requireOffice(scope);
        requireTrip(scope, tripId);
        return photo(scope, tripId, messageId);
    }

    @Transactional(readOnly = true)
    public List<UnreadTripView> officeUnread(CompanyScope scope) {
        requireOffice(scope);
        return messages.unreadForOffice(scope.companyId(), MAX_UNREAD_TRIPS).stream()
                .map(row -> new UnreadTripView(row.tripId(), row.shipmentNumber(), row.unreadCount(),
                        row.lastMessageAt()))
                .toList();
    }

    // --- shared ----------------------------------------------------------------------------------

    private TripMessageThreadView send(CompanyScope scope, UUID tripId, String rawKey, SendCommand command,
            MessageAuthorSide side) {
        String key = requireKey(rawKey);
        UUID actorId = actors.requireAppUserId();
        // The row lock serialises the same message sent twice at once: the second finds the first's key.
        Trip trip = trips.findByIdAndCompanyIdForUpdate(tripId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found."));

        var previous = messages.findByKey(scope.companyId(), actorId, key);
        if (previous.isPresent()) {
            if (!previous.get().tripId().equals(tripId)) {
                throw new IdempotencyConflictException(
                        "This Idempotency-Key was already used for another message. Send this one with a new key.");
            }
            return thread(scope, trip, side);
        }

        String body = command.body() == null || command.body().isBlank() ? null : command.body().strip();
        if (body != null && body.length() > MAX_BODY) {
            throw new InvalidRequestException("A message is at most " + MAX_BODY + " characters.");
        }
        EvidenceUpload photo = command.photo();
        if (body == null && photo == null) {
            throw new InvalidRequestException("Write something or attach a photo.");
        }
        if (photo != null && !evidence.isEnabled()) {
            throw new InvalidRequestException("This system does not store photos. Send the message without it.");
        }
        DocumentEvidenceStore.Stored stored = photo == null ? null
                : evidence.store(scope.companyId(), DocumentEvidenceType.PHOTO, photo);

        OffsetDateTime now = OffsetDateTime.now(clock);
        OffsetDateTime sentAt = command.sentAt() == null || command.sentAt().isAfter(now) ? now : command.sentAt();
        UUID messageId = messages.insert(new NewMessage(scope.companyId(), tripId, actorId, side, body,
                stored == null ? null : stored.object().storageKey(), stored == null ? null : stored.contentType(),
                stored == null ? null : stored.object().sizeBytes(),
                stored == null ? null : stored.object().checksumSha256(), sentAt, key));

        if (side == MessageAuthorSide.OFFICE) {
            driverPush.officeMessage(scope, trip, messageId, body, stored != null, sentAt);
        }
        if (side == MessageAuthorSide.CARRIER) {
            messages.firstUnread(scope.companyId(), tripId, MessageAuthorSide.CARRIER)
                    .ifPresent(first -> alerts.messageReceived(scope, trip, first, sentAt));
        }
        return thread(scope, trip, side);
    }

    private TripMessageThreadView thread(CompanyScope scope, Trip trip, MessageAuthorSide reader) {
        UUID me = actors.current().map(actor -> actor.appUserId()).orElse(null);
        List<MessageRow> rows = messages.thread(scope.companyId(), trip.id());
        List<TripMessageView> views = rows.stream()
                .map(row -> new TripMessageView(row.id(), row.authorSide(), row.authorName(), row.body(),
                        row.photoStorageKey() != null, row.sentAt(), row.readAt(),
                        me != null && me.equals(row.authorAppUserId())))
                .toList();
        int unread = (int) rows.stream()
                .filter(row -> row.authorSide() != reader && row.readAt() == null)
                .count();
        return new TripMessageThreadView(trip.id(), trip.shipmentNumber(), views, unread, evidence.isEnabled());
    }

    private DeliveryEvidenceDownload photo(CompanyScope scope, UUID tripId, UUID messageId) {
        MessageRow row = messages.find(scope.companyId(), tripId, messageId)
                .filter(message -> message.photoStorageKey() != null)
                .orElseThrow(() -> new ResourceNotFoundException("Photo not found on this trip."));
        StoredObjectContent content = evidence.open(scope.companyId(), row.photoStorageKey());
        String extension = row.photoStorageKey().substring(row.photoStorageKey().lastIndexOf('.') + 1)
                .toLowerCase(Locale.ROOT);
        return new DeliveryEvidenceDownload(row.photoContentType(), "chat-" + row.id() + "." + extension,
                content.sizeBytes(), content.stream());
    }

    private Trip requireTrip(CompanyScope scope, UUID tripId) {
        return trips.findByIdAndCompanyId(tripId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found."));
    }

    static void requireOffice(CompanyScope scope) {
        if (scope.isCarrierScoped()) {
            throw new AccessDeniedException("This is the office's side of the trip chat.");
        }
    }

    static String requireKey(String key) {
        if (key == null || key.isBlank()) {
            throw new InvalidRequestException("The Idempotency-Key header is required.");
        }
        String trimmed = key.trim();
        if (trimmed.length() > MAX_KEY) {
            throw new InvalidRequestException("The Idempotency-Key header must be at most " + MAX_KEY + " characters.");
        }
        return trimmed;
    }
}
