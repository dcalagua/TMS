package com.ebim.tms.orders.application;

import com.ebim.tms.orders.application.port.DeliverySurveyStorePort;
import com.ebim.tms.orders.application.port.TrackingLinkStorePort;
import com.ebim.tms.orders.application.port.TransportOrderStorePort;
import com.ebim.tms.orders.domain.CustomerTrackingStatus;
import com.ebim.tms.orders.domain.DeliverySurvey;
import com.ebim.tms.orders.domain.PublicDisclosure;
import com.ebim.tms.orders.domain.TrackingLink;
import com.ebim.tms.orders.domain.TrackingTimeline;
import com.ebim.tms.orders.domain.TransportOrder;
import com.ebim.tms.shared.pdf.DeliveryReceiptPdf;
import com.ebim.tms.shared.reference.CarrierLookupPort;
import com.ebim.tms.shared.reference.DestinationLookupPort;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.OrderTrackingPort;
import com.ebim.tms.shared.reference.OrderTrackingPort.OrderTrackingLeg;
import com.ebim.tms.shared.reference.ProofOfDeliveryPort;
import com.ebim.tms.shared.reference.VehicleCapacityReference;
import com.ebim.tms.shared.reference.VehicleLookupPort;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.settings.CompanySettingsPort;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The scoped half of a public tracking read (ADR-029 decision 3): everything after the token resolved.
 *
 * <p>A bean of its own so that its transaction - and therefore its connection - begins <em>after</em>
 * {@link PublicTrackingAuthentication} is on the context. The connection is then {@code tms_app} bound to
 * the link's company, and every statement here is filtered by RLS to that tenant in addition to naming
 * the company and the order itself.
 *
 * <p>Answers empty for every reason a link does not work - revoked, expired, order gone - so the caller
 * turns them all into the same 404 (ADR-029 T6).
 */
@Service
public class PublicTrackingProjector {

    private final TrackingLinkStorePort links;
    private final TransportOrderStorePort orders;
    private final OrderTrackingPort orderTracking;
    private final DestinationLookupPort destinations;
    private final CarrierLookupPort carriers;
    private final VehicleLookupPort vehicles;
    private final CompanySettingsPort settings;
    private final TrackingLinkProperties properties;
    private final Clock clock;
    private final DeliverySurveyStorePort surveys;
    private final ProofOfDeliveryPort proofOfDelivery;

    @SuppressWarnings("java:S107")
    public PublicTrackingProjector(TrackingLinkStorePort links, TransportOrderStorePort orders,
            OrderTrackingPort orderTracking, DestinationLookupPort destinations, CarrierLookupPort carriers,
            VehicleLookupPort vehicles, CompanySettingsPort settings, TrackingLinkProperties properties, Clock clock,
            DeliverySurveyStorePort surveys, ProofOfDeliveryPort proofOfDelivery) {
        this.proofOfDelivery = proofOfDelivery;
        this.surveys = surveys;
        this.links = links;
        this.orders = orders;
        this.orderTracking = orderTracking;
        this.destinations = destinations;
        this.carriers = carriers;
        this.vehicles = vehicles;
        this.settings = settings;
        this.properties = properties;
        this.clock = clock;
    }

    /** A link that works right now, with what was read to decide so. */
    private record LiveLink(TrackingLink link, TransportOrder order, TrackingTimeline timeline,
            OffsetDateTime expiresAt, OffsetDateTime now) {
    }

    /** Every reason a link does not work - revoked, expired, order gone - is the same empty (T6). */
    private Optional<LiveLink> live(CompanyScope scope, UUID linkId) {
        UUID companyId = scope.companyId();
        Optional<TrackingLink> found = links.findByIdAndCompanyId(linkId, companyId);
        if (found.isEmpty() || found.get().isRevoked()) {
            return Optional.empty();
        }
        TrackingLink link = found.get();
        Optional<TransportOrder> foundOrder = orders.findByIdAndCompanyId(link.orderId(), companyId);
        if (foundOrder.isEmpty()) {
            return Optional.empty();
        }
        TransportOrder order = foundOrder.get();

        TrackingTimeline timeline = TrackingTimeline.of(order.status(), order.createdAt(), order.updatedAt(),
                orderTracking.legsOf(order.id(), order.destinationId(), companyId));
        OffsetDateTime now = OffsetDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
        OffsetDateTime expiresAt = link.effectiveExpiry(timeline.closedAt(), properties.afterClosure());
        if (!expiresAt.isAfter(now)) {
            return Optional.empty();
        }
        return Optional.of(new LiveLink(link, order, timeline, expiresAt, now));
    }

    /**
     * The order may be rated once it reached a delivery outcome - delivered, partly, rejected or not
     * delivered. A cancelled order was never handed over, and a running one has nothing to rate yet.
     */
    static boolean surveyable(CustomerTrackingStatus status) {
        return status == CustomerTrackingStatus.DELIVERED || status == CustomerTrackingStatus.PARTIALLY_DELIVERED
                || status == CustomerTrackingStatus.REJECTED || status == CustomerTrackingStatus.NOT_DELIVERED;
    }

    private PublicTrackingView.Survey surveyOf(UUID companyId, UUID orderId, CustomerTrackingStatus status) {
        Optional<DeliverySurvey> onFile = surveys.findByCompanyIdAndOrderId(companyId, orderId);
        if (onFile.isPresent()) {
            return new PublicTrackingView.Survey(false, true, onFile.get().rating());
        }
        return new PublicTrackingView.Survey(surveyable(status), false, null);
    }

    /**
     * The one write of the anonymous area (V80, ADR-029 addendum): a rating for the link's order. Same
     * checks as a read - the link must work right now - plus the order must be surveyable. Idempotent:
     * when a rating is on file for the order (through this link or another), it is returned unchanged.
     *
     * @return empty for every refusal, which the caller turns into the same 404 a dead link gets
     */
    @Transactional
    public Optional<PublicSurveyView> submitSurvey(CompanyScope scope, UUID linkId, PublicSurveyRequest request) {
        Optional<LiveLink> found = live(scope, linkId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        LiveLink live = found.get();
        UUID companyId = scope.companyId();
        Optional<DeliverySurvey> existing = surveys.findByCompanyIdAndOrderId(companyId, live.order().id());
        if (existing.isPresent()) {
            return Optional.of(toView(existing.get(), true));
        }
        if (!surveyable(live.timeline().status())) {
            return Optional.empty();
        }
        // Validated by the entity's factory (rating range, comment length) before the statement runs.
        DeliverySurvey candidate = DeliverySurvey.submit(companyId, live.order().id(), live.link().id(),
                request.rating(), request.comment(), live.now());
        int inserted = surveys.insertIfAbsent(companyId, candidate.orderId(), candidate.trackingLinkId(),
                candidate.rating(), candidate.comment(), candidate.createdAt());
        return surveys.findByCompanyIdAndOrderId(companyId, live.order().id())
                .map(onFile -> toView(onFile, inserted == 0));
    }

    private static PublicSurveyView toView(DeliverySurvey survey, boolean alreadySubmitted) {
        return new PublicSurveyView(survey.rating(), survey.comment(), survey.createdAt(), alreadySubmitted);
    }

    @Transactional
    public Optional<PublicTrackingView> project(CompanyScope scope, UUID linkId) {
        Optional<LiveLink> found = live(scope, linkId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        UUID companyId = scope.companyId();
        TrackingLink link = found.get().link();
        TransportOrder order = found.get().order();
        TrackingTimeline timeline = found.get().timeline();
        OffsetDateTime expiresAt = found.get().expiresAt();
        OffsetDateTime now = found.get().now();
        links.recordView(link.id(), companyId, now);

        OrderTrackingLeg leg = timeline.currentLeg();
        PublicDisclosure.ArrivalWindow window = leg == null || timeline.hasOutcome() || leg.stopArrivedAt() != null
                ? null
                : PublicDisclosure.arrivalWindow(leg.stopEtaArrivalAt(), leg.planningDate(),
                        leg.serviceWindowStart(), leg.serviceWindowEnd(), scope.zoneId());

        return Optional.of(new PublicTrackingView(
                scope.companyName(),
                order.orderNumber(),
                firstNonBlank(order.externalReference(), order.customerReference()),
                destinationName(order.destinationId(), companyId),
                timeline.status(),
                timeline.steps().stream()
                        .map(step -> new PublicTrackingView.Step(step.code(), step.state(), step.at(), step.outcome()))
                        .toList(),
                window == null ? null : new PublicTrackingView.ArrivalWindow(window.from(), window.to(),
                        PublicTrackingView.ArrivalBasis.valueOf(window.basis())),
                leg == null ? null : carrierName(leg.carrierId(), companyId),
                leg == null ? null : plate(leg.vehicleId(), companyId),
                proofOfDelivery(leg),
                scope.zoneId().getId(),
                expiresAt,
                now,
                surveyOf(companyId, order.id(), timeline.status())));
    }

    /** The «Constancia de entrega» PDF, named and rendered. */
    public record ReceiptFile(String fileName, byte[] content) {
    }

    /**
     * The order's «Constancia de entrega» as a PDF (V93, ADR-041 section 3): same live-link checks as the
     * page, then the latest handover planning recorded for the order. Empty - the same 404 as a dead link -
     * while the order has not been handed over. The disclosure is the page's: receiver as first name and
     * initial, plate per {@code tracking_plate_display}, no driver, no address, no internal id.
     */
    @Transactional(readOnly = true)
    public Optional<ReceiptFile> receipt(CompanyScope scope, UUID linkId) {
        Optional<LiveLink> found = live(scope, linkId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        UUID companyId = scope.companyId();
        TransportOrder order = found.get().order();
        Optional<ProofOfDeliveryPort.ProofOfDeliveryRecord> record =
                proofOfDelivery.latestHandoverOf(order.id(), companyId);
        if (record.isEmpty()) {
            return Optional.empty();
        }
        ProofOfDeliveryPort.ProofOfDeliveryRecord pod = record.get();
        DeliveryReceiptComposer.Facts facts = new DeliveryReceiptComposer.Facts(scope.companyName(),
                order.orderNumber(), firstNonBlank(order.externalReference(), order.customerReference()),
                destinationName(order.destinationId(), companyId), carrierName(pod.carrierId(), companyId),
                plate(pod.vehicleId(), companyId), scope.zoneId(), found.get().now());
        byte[] pdf = DeliveryReceiptPdf.render(DeliveryReceiptComposer.compose(facts, pod));
        return Optional.of(new ReceiptFile(DeliveryReceiptComposer.fileName(order.orderNumber()), pdf));
    }

    private String destinationName(UUID destinationId, UUID companyId) {
        MasterReference destination = destinations.findAllInCompany(Set.of(destinationId), companyId).get(destinationId);
        return destination == null ? null : destination.name();
    }

    private String carrierName(UUID carrierId, UUID companyId) {
        if (carrierId == null) {
            return null;
        }
        MasterReference carrier = carriers.findAllInCompany(Set.of(carrierId), companyId).get(carrierId);
        return carrier == null ? null : carrier.name();
    }

    private String plate(UUID vehicleId, UUID companyId) {
        if (vehicleId == null) {
            return null;
        }
        VehicleCapacityReference vehicle = vehicles.findAllInCompany(Set.of(vehicleId), companyId).get(vehicleId);
        return vehicle == null
                ? null
                : PublicDisclosure.plate(vehicle.licensePlate(), settings.settingsOf(companyId).trackingPlateDisplay());
    }

    /** Only once an outcome with a handover is recorded: a failed attempt has no receiver to name. */
    private static PublicTrackingView.ProofOfDelivery proofOfDelivery(OrderTrackingLeg leg) {
        if (leg == null || leg.deliveryResult() == null || leg.deliveredAt() == null
                || !("DELIVERED".equals(leg.deliveryResult()) || "PARTIAL".equals(leg.deliveryResult()))) {
            return null;
        }
        return new PublicTrackingView.ProofOfDelivery(PublicDisclosure.receiver(leg.receiverName()), leg.deliveredAt());
    }

    private static String firstNonBlank(String first, String second) {
        if (first != null && !first.isBlank()) {
            return first.trim();
        }
        return second == null || second.isBlank() ? null : second.trim();
    }
}
