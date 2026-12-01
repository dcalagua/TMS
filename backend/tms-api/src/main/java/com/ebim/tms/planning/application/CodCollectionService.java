package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.DeliveryResult;
import com.ebim.tms.planning.domain.OrderDelivery;
import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.planning.infrastructure.CodCollectionStore;
import com.ebim.tms.planning.infrastructure.CodCollectionStore.CollectionRow;
import com.ebim.tms.planning.infrastructure.CodCollectionStore.HandoverRow;
import com.ebim.tms.planning.infrastructure.OrderDeliveryRepository;
import com.ebim.tms.planning.infrastructure.TripRepository;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditAction;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.audit.AuditAggregateType;
import com.ebim.tms.shared.audit.AuditRecorder;
import com.ebim.tms.shared.reference.CashOnDeliveryLookupPort;
import com.ebim.tms.shared.reference.CashOnDeliveryLookupPort.CashOnDeliveryTerms;
import com.ebim.tms.shared.reference.CashPaymentMethod;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.storage.EvidenceStoragePort;
import com.ebim.tms.shared.storage.EvidenceStorageProperties;
import com.ebim.tms.shared.storage.StoredObject;
import com.ebim.tms.shared.storage.StoredObjectContent;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cash on delivery as it happens (V93, ADR-041 section 2): the payments a driver takes at the door,
 * the corrections the office books, and the driver's cash hand-over with four eyes.
 *
 * <p><b>D-01.</b> Nothing here moves money: a row says what a person reported - "the shop paid S/ 150
 * in cash", "I counted S/ 1 230 in the envelope" - and the ERP books it. There is no bank, no wallet
 * API, no receipt numbering.
 *
 * <h2>The rules of a collection</h2>
 * <ul>
 *   <li>the order has cash-on-delivery terms, and the collection is in their currency, by one of their
 *       accepted methods, above zero, with at most two decimals;</li>
 *   <li>the order was handed over at that stop of that trip (DELIVERED or PARTIAL) - nothing is collected
 *       for goods the customer did not receive;</li>
 *   <li>the net covered for the order (every method, CREDIT included, corrections included, on any trip)
 *       never exceeds the terms: change given at the door is not a collection;</li>
 *   <li>a photo of the voucher, when sent, is held to the evidence allow-list and size, and stored with
 *       the same port as every other evidence (ADR-006/ADR-020), never as a URL.</li>
 * </ul>
 *
 * <p>The caller locks the trip first ({@code FOR UPDATE}): the portal through
 * {@link PortalExecutionService}, the office here. Two collections for the same order therefore cannot
 * both pass the ceiling check.
 */
@Service
public class CodCollectionService {

    static final int MAX_REFERENCE = 100;
    static final int MAX_NOTES = 500;
    private static final Set<DeliveryResult> HANDED_OVER = EnumSet.of(DeliveryResult.DELIVERED, DeliveryResult.PARTIAL);
    private static final Set<TripStatus> OFFICE_WINDOW = EnumSet.of(TripStatus.IN_TRANSIT, TripStatus.COMPLETED);

    /** Where a collection was typed: at the door, or in the office. Mirrors {@code ck_cod_collection_source}. */
    public enum Source {
        CARRIER_PORTAL,
        OFFICE
    }

    /**
     * One payment as the driver or the clerk reports it.
     *
     * @param currency null takes the order's
     * @param collectedAt null is now
     * @param voucher an optional photo of the voucher, the transfer screen or the cheque
     */
    public record CollectionCommand(CashPaymentMethod method, BigDecimal amount, String currency, String reference,
            String notes, OffsetDateTime collectedAt, EvidenceUpload voucher) {
    }

    /** An office correction: signed, with a reason. */
    public record AdjustmentCommand(CashPaymentMethod method, BigDecimal amount, String reason, String notes) {
    }

    /** The office's count of the cash a driver handed in. */
    public record HandoverCommand(String currency, BigDecimal handedAmount, String notes) {
    }

    /** A decision on a count: the version the decider saw, and a reason when rejecting. */
    public record HandoverDecision(Long version, String reason) {
    }

    private final CodCollectionStore store;
    private final CashOnDeliveryLookupPort terms;
    private final OrderDeliveryRepository deliveries;
    private final TripRepository trips;
    private final EvidenceStoragePort storage;
    private final EvidenceStorageProperties storageProperties;
    private final AuditRecorder audit;
    private final AuditActorProvider actors;
    private final Clock clock;

    @SuppressWarnings("java:S107")
    public CodCollectionService(CodCollectionStore store, CashOnDeliveryLookupPort terms,
            OrderDeliveryRepository deliveries, TripRepository trips, EvidenceStoragePort storage,
            EvidenceStorageProperties storageProperties, AuditRecorder audit, AuditActorProvider actors,
            Clock clock) {
        this.store = store;
        this.terms = terms;
        this.deliveries = deliveries;
        this.trips = trips;
        this.storage = storage;
        this.storageProperties = storageProperties;
        this.audit = audit;
        this.actors = actors;
        this.clock = clock;
    }

    // --- collections ---------------------------------------------------------------------

    /**
     * Records one payment for an order at a stop. Joins the caller's transaction; the caller has locked
     * the trip and checked who may act on it. Every check runs before the voucher is stored.
     */
    @Transactional
    public CollectionRow collect(CompanyScope scope, Trip trip, UUID stopId, UUID orderId, CollectionCommand command,
            Source source) {
        UUID companyId = scope.companyId();
        if (command == null || command.method() == null) {
            throw new InvalidRequestException("method is required: CASH, TRANSFER, YAPE_PLIN, CHECK or CREDIT.");
        }
        CashOnDeliveryTerms orderTerms = requireTerms(companyId, orderId);
        String currency = command.currency() == null || command.currency().isBlank() ? orderTerms.currency()
                : command.currency().trim().toUpperCase(Locale.ROOT);
        if (!currency.equals(orderTerms.currency())) {
            throw new InvalidRequestException("This order is collected in " + orderTerms.currency()
                    + ". TMS converts no currency.");
        }
        if (!orderTerms.accepts(command.method())) {
            throw new InvalidRequestException("This order does not accept " + command.method() + ". Accepted: "
                    + orderTerms.acceptedMethods() + ".");
        }
        BigDecimal amount = requireAmount(command.amount(), false);
        String reference = optionalText("reference", command.reference(), MAX_REFERENCE);
        String notes = optionalText("notes", command.notes(), MAX_NOTES);

        OrderDelivery delivery = deliveries.findByCompanyIdAndTripStopIdAndOrderId(companyId, stopId, orderId)
                .filter(found -> found.tripId().equals(trip.id()))
                .orElseThrow(() -> new ConflictException("Record the delivery of this order first: nothing is"
                        + " collected for goods the customer has not received."));
        if (!HANDED_OVER.contains(delivery.result())) {
            throw new ConflictException("The delivery of this order is " + delivery.result()
                    + ": nothing is collected for goods the customer did not receive.");
        }

        BigDecimal covered = coveredSoFar(companyId, orderId);
        if (covered.add(amount).compareTo(orderTerms.amount()) > 0) {
            throw new ConflictException("That is more than this order asks: " + orderTerms.currency() + " "
                    + orderTerms.amount().toPlainString() + ", of which " + covered.toPlainString()
                    + " is already recorded. Change given at the door is not a collection.");
        }

        OffsetDateTime collectedAt = command.collectedAt() == null ? now() : command.collectedAt();
        StoredObject voucher = storeVoucher(companyId, command.voucher());
        String voucherType = voucher == null ? null : normalisedType(command.voucher());
        CollectionRow saved = store.insert(new CodCollectionStore.NewCollection(companyId, trip.id(), stopId, orderId,
                "COLLECTION", command.method(), currency, amount, reference, notes, null, collectedAt,
                source.name(), actors.requireAppUserId(), voucher == null ? null : voucher.storageKey(), voucherType,
                voucher == null ? null : voucher.sizeBytes(), voucher == null ? null : voucher.checksumSha256()));

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("shipmentNumber", trip.shipmentNumber());
        detail.put("orderId", orderId.toString());
        detail.put("collectionId", saved.id().toString());
        detail.put("method", command.method().name());
        detail.put("currency", currency);
        detail.put("amount", amount.toPlainString());
        detail.put("source", source.name());
        detail.put("voucher", voucher != null);
        audit.record(scope, AuditAggregateType.TRIP, trip.id(), AuditAction.COD_COLLECTED, detail);
        return saved;
    }

    /** The office's recording of a payment the driver could not enter: the trip on the road or closed. */
    @Transactional
    public UUID collectInOffice(CompanyScope scope, UUID tripId, UUID stopId, UUID orderId,
            CollectionCommand command) {
        Trip trip = lockOfficeTrip(scope, tripId);
        return collect(scope, trip, stopId, orderId, command, Source.OFFICE).id();
    }

    /**
     * A signed correction, always the office's and always with a reason. The order's net stays between
     * zero and its terms; the method says which pocket the correction is in (a cash mistake moves what
     * the driver must hand in).
     */
    @Transactional
    public UUID adjust(CompanyScope scope, UUID tripId, UUID orderId, AdjustmentCommand command) {
        Trip trip = lockOfficeTrip(scope, tripId);
        UUID companyId = scope.companyId();
        if (command == null || command.method() == null) {
            throw new InvalidRequestException("method is required.");
        }
        BigDecimal amount = requireAmount(command.amount(), true);
        String reason = optionalText("reason", command.reason(), MAX_NOTES);
        if (reason == null) {
            throw new InvalidRequestException("A correction needs its reason.");
        }
        String notes = optionalText("notes", command.notes(), MAX_NOTES);
        CashOnDeliveryTerms orderTerms = terms.termsOf(Set.of(orderId), companyId).get(orderId);
        java.util.List<CollectionRow> onTrip = store.forTrip(companyId, tripId).stream()
                .filter(row -> row.orderId().equals(orderId)).toList();
        if (onTrip.isEmpty() && orderTerms == null) {
            throw new ResourceNotFoundException("This order has nothing collected or to collect on this trip.");
        }
        String currency = orderTerms != null ? orderTerms.currency() : onTrip.get(0).currency();
        UUID stopId = onTrip.isEmpty() ? stopOfOrder(companyId, tripId, orderId) : onTrip.get(0).tripStopId();

        BigDecimal covered = coveredSoFar(companyId, orderId);
        BigDecimal after = covered.add(amount);
        if (after.signum() < 0) {
            throw new ConflictException("The correction would leave less than nothing collected for this order.");
        }
        if (amount.signum() > 0 && orderTerms != null && after.compareTo(orderTerms.amount()) > 0) {
            throw new ConflictException("The correction would collect more than the order asks ("
                    + orderTerms.amount().toPlainString() + "). Correct the order's amount first.");
        }
        BigDecimal methodNet = onTrip.stream().filter(row -> row.method() == command.method())
                .map(CollectionRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (methodNet.add(amount).signum() < 0) {
            throw new ConflictException("Less than " + amount.negate().toPlainString() + " was recorded as "
                    + command.method() + " on this trip.");
        }

        CollectionRow saved = store.insert(new CodCollectionStore.NewCollection(companyId, tripId, stopId, orderId,
                "ADJUSTMENT", command.method(), currency, amount, null, notes, reason, now(), Source.OFFICE.name(),
                actors.requireAppUserId(), null, null, null, null));
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("shipmentNumber", trip.shipmentNumber());
        detail.put("orderId", orderId.toString());
        detail.put("collectionId", saved.id().toString());
        detail.put("method", command.method().name());
        detail.put("currency", currency);
        detail.put("amount", amount.toPlainString());
        detail.put("reason", reason);
        audit.record(scope, AuditAggregateType.TRIP, tripId, AuditAction.COD_ADJUSTED, detail);
        return saved.id();
    }

    /** The voucher of one collection, for the office's download: this company, this trip, this row. */
    @Transactional(readOnly = true)
    public DeliveryEvidenceDownload voucher(CompanyScope scope, UUID tripId, UUID collectionId) {
        trips.findByIdAndCompanyId(tripId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found."));
        CollectionRow row = store.find(scope.companyId(), tripId, collectionId)
                .filter(CollectionRow::hasVoucher)
                .orElseThrow(() -> new ResourceNotFoundException("Voucher not found."));
        StoredObjectContent content = storage.open(scope.companyId(), row.voucherStorageKey());
        String extension = row.voucherStorageKey().substring(row.voucherStorageKey().lastIndexOf('.') + 1);
        return new DeliveryEvidenceDownload(row.voucherContentType(), "voucher-" + row.id() + "." + extension,
                content.sizeBytes(), content.stream());
    }

    // --- hand-over -----------------------------------------------------------------------

    /**
     * The first pair of eyes: the clerk records what they counted. The expected figure is frozen from
     * the collections at this moment - cash and cheques, net of corrections - so a later collection
     * cannot silently change what was agreed; it makes {@link #confirm} refuse instead.
     */
    @Transactional
    public UUID recordHandover(CompanyScope scope, UUID tripId, HandoverCommand command) {
        Trip trip = lockOfficeTrip(scope, tripId);
        UUID companyId = scope.companyId();
        if (command == null || command.currency() == null || !command.currency().trim().matches("[A-Za-z]{3}")) {
            throw new InvalidRequestException("currency is required (ISO 4217).");
        }
        String currency = command.currency().trim().toUpperCase(Locale.ROOT);
        BigDecimal handed = command.handedAmount();
        if (handed == null || handed.signum() < 0) {
            throw new InvalidRequestException("handedAmount is required and cannot be negative.");
        }
        handed = scaled(handed);
        String notes = optionalText("notes", command.notes(), MAX_NOTES);
        if (store.liveHandover(companyId, tripId, currency).isPresent()) {
            throw new ConflictException("This trip's " + currency + " hand-over is already recorded. Reject it to"
                    + " count again.");
        }
        BigDecimal expected = store.handedInNet(companyId, tripId, currency);
        if (expected.signum() < 0) {
            expected = BigDecimal.ZERO;
        }
        HandoverRow saved;
        try {
            saved = store.insertHandover(companyId, tripId, trip.driverId(), currency, expected, handed, notes,
                    actors.requireAppUserId(), now());
        } catch (DuplicateKeyException raced) {
            throw new ConflictException("This trip's " + currency + " hand-over was just recorded by somebody else.");
        }
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("shipmentNumber", trip.shipmentNumber());
        detail.put("tripId", tripId.toString());
        detail.put("currency", currency);
        detail.put("expectedAmount", expected.toPlainString());
        detail.put("handedAmount", handed.toPlainString());
        detail.put("difference", saved.difference().toPlainString());
        audit.record(scope, AuditAggregateType.COD_HANDOVER, saved.id(), AuditAction.COD_HANDOVER_RECORDED, detail);
        return saved.id();
    }

    /**
     * The second pair of eyes. Refused to whoever recorded the count (V67's rule: confirming is what
     * closes the driver's debt, so it takes somebody else), to a stale version, and when the collections
     * changed since the count.
     *
     * @return the hand-over's trip
     */
    @Transactional
    public UUID confirm(CompanyScope scope, UUID handoverId, HandoverDecision decision) {
        UUID companyId = scope.companyId();
        HandoverRow handover = requirePending(companyId, handoverId);
        Trip trip = lockOfficeTrip(scope, handover.tripId());
        UUID actor = actors.requireAppUserId();
        if (actor.equals(handover.recordedBy())) {
            throw new ConflictException("The person who counted the cash cannot confirm the count."
                    + " Somebody else has to confirm this hand-over.");
        }
        requireVersion(handover, decision);
        BigDecimal expectedNow = store.handedInNet(companyId, handover.tripId(), handover.currency()).max(BigDecimal.ZERO);
        if (expectedNow.compareTo(handover.expectedAmount()) != 0) {
            throw new ConflictException("Collections changed since the count (expected "
                    + handover.expectedAmount().toPlainString() + ", now " + expectedNow.toPlainString()
                    + "). Reject this hand-over and count again.");
        }
        if (!store.confirm(companyId, handoverId, handover.version(), actor, now())) {
            throw new ConflictException("This hand-over was decided by somebody else meanwhile.");
        }
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("shipmentNumber", trip.shipmentNumber());
        detail.put("currency", handover.currency());
        detail.put("expectedAmount", handover.expectedAmount().toPlainString());
        detail.put("handedAmount", handover.handedAmount().toPlainString());
        detail.put("difference", handover.difference().toPlainString());
        audit.record(scope, AuditAggregateType.COD_HANDOVER, handoverId, AuditAction.COD_HANDOVER_CONFIRMED, detail);
        return handover.tripId();
    }

    /**
     * A wrong count is rejected with a reason - by anyone who may confirm, the counter included, for
     * V67's reason: refusing commits nothing, and a clerk must be able to undo their own typo.
     */
    @Transactional
    public UUID reject(CompanyScope scope, UUID handoverId, HandoverDecision decision) {
        UUID companyId = scope.companyId();
        HandoverRow handover = requirePending(companyId, handoverId);
        Trip trip = lockOfficeTrip(scope, handover.tripId());
        String reason = decision == null ? null : optionalText("reason", decision.reason(), MAX_NOTES);
        if (reason == null) {
            throw new InvalidRequestException("A rejection needs its reason.");
        }
        requireVersion(handover, decision);
        if (!store.reject(companyId, handoverId, handover.version(), actors.requireAppUserId(), now(), reason)) {
            throw new ConflictException("This hand-over was decided by somebody else meanwhile.");
        }
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("shipmentNumber", trip.shipmentNumber());
        detail.put("currency", handover.currency());
        detail.put("reason", reason);
        audit.record(scope, AuditAggregateType.COD_HANDOVER, handoverId, AuditAction.COD_HANDOVER_REJECTED, detail);
        return handover.tripId();
    }

    // --- helpers -------------------------------------------------------------------------

    private CashOnDeliveryTerms requireTerms(UUID companyId, UUID orderId) {
        CashOnDeliveryTerms found = terms.termsOf(Set.of(orderId), companyId).get(orderId);
        if (found == null) {
            throw new ConflictException("This order has nothing to collect on delivery.");
        }
        return found;
    }

    /** The net covered for the order on every trip: money and credit, corrections included. */
    private BigDecimal coveredSoFar(UUID companyId, UUID orderId) {
        return store.forOrder(companyId, orderId).stream().map(CollectionRow::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private UUID stopOfOrder(UUID companyId, UUID tripId, UUID orderId) {
        return deliveries.findByCompanyIdAndTripId(companyId, tripId).stream()
                .filter(delivery -> delivery.orderId().equals(orderId))
                .map(OrderDelivery::tripStopId)
                .findFirst()
                .orElseThrow(() -> new ConflictException("This order has no delivery recorded on this trip."));
    }

    private Trip lockOfficeTrip(CompanyScope scope, UUID tripId) {
        Trip trip = trips.findByIdAndCompanyIdForUpdate(tripId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found."));
        if (!OFFICE_WINDOW.contains(trip.status())) {
            throw new ConflictException("Trip " + trip.shipmentNumber() + " is " + trip.status()
                    + ": cash on delivery is recorded once the trip is on the road.");
        }
        return trip;
    }

    private HandoverRow requirePending(UUID companyId, UUID handoverId) {
        HandoverRow handover = store.findHandover(companyId, handoverId)
                .orElseThrow(() -> new ResourceNotFoundException("Hand-over not found."));
        if (!"PENDING".equals(handover.status())) {
            throw new ConflictException("This hand-over is already " + handover.status() + ".");
        }
        return handover;
    }

    private static void requireVersion(HandoverRow handover, HandoverDecision decision) {
        if (decision != null && decision.version() != null && decision.version() != handover.version()) {
            throw new ConflictException("This hand-over changed since you opened it. Reload it.");
        }
    }

    private StoredObject storeVoucher(UUID companyId, EvidenceUpload voucher) {
        if (voucher == null) {
            return null;
        }
        if (!storage.isEnabled()) {
            throw new InvalidRequestException("This system does not store photos. Record the payment without the"
                    + " voucher.");
        }
        String contentType = normalisedType(voucher);
        if (contentType == null || !contentType.startsWith("image/") || !storageProperties.allows(contentType)) {
            throw new InvalidRequestException("The voucher must be a photo (" + String.join(", ",
                    storageProperties.allowedContentTypes().stream().filter(type -> type.startsWith("image/")).toList())
                    + ").");
        }
        try (InputStream content = voucher.content()) {
            return storage.store(companyId, contentType, voucher.fileName(), content, storageProperties.maxBytes());
        } catch (IOException unreadable) {
            throw new InvalidRequestException("The voucher could not be read. Try uploading it again.");
        }
    }

    private static String normalisedType(EvidenceUpload upload) {
        return upload == null || upload.contentType() == null ? null
                : upload.contentType().trim().toLowerCase(Locale.ROOT);
    }

    /** Above zero (or, for a correction, anything but zero), at most two decimals. */
    static BigDecimal requireAmount(BigDecimal amount, boolean signed) {
        if (amount == null || (signed ? amount.signum() == 0 : amount.signum() <= 0)) {
            throw new InvalidRequestException(signed ? "amount cannot be zero." : "amount must be greater than zero.");
        }
        BigDecimal scaled = scaled(amount);
        if (scaled.abs().compareTo(new BigDecimal("999999999999.99")) > 0) {
            throw new InvalidRequestException("amount is too large.");
        }
        return scaled;
    }

    private static BigDecimal scaled(BigDecimal amount) {
        if (amount.stripTrailingZeros().scale() > 2) {
            throw new InvalidRequestException("amount takes at most two decimals.");
        }
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static String optionalText(String field, String value, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > max) {
            throw new InvalidRequestException(field + " must be at most " + max + " characters.");
        }
        return trimmed;
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
    }
}
