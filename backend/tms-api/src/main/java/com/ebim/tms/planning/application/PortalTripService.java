package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.DocumentDelivery;
import com.ebim.tms.planning.domain.DocumentDeliveryEvidence;
import com.ebim.tms.planning.domain.PlanningRun;
import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.planning.infrastructure.DocumentDeliveryEvidenceRepository;
import com.ebim.tms.planning.infrastructure.DocumentDeliveryQueries;
import com.ebim.tms.planning.infrastructure.DocumentDeliveryQueries.PortalTripRow;
import com.ebim.tms.planning.infrastructure.DocumentDeliveryRepository;
import com.ebim.tms.planning.infrastructure.PlanningRunRepository;
import com.ebim.tms.planning.infrastructure.CodCollectionStore;
import com.ebim.tms.planning.infrastructure.TripRepository;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.reference.CashOnDeliveryLookupPort;
import com.ebim.tms.shared.reference.LatestPositionPort;
import com.ebim.tms.shared.reference.ReportedPosition;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.OrderReferencePort;
import com.ebim.tms.shared.reference.OriginLookupPort;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.storage.StoredObjectContent;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What a carrier user reads in the portal (ADR-018): the trips assigned to their carrier - since ADR-044
 * every committed trip, dispatched or not, and for a driver only the trips assigned to them - and the
 * documents to report on each.
 *
 * <p>The carrier comes from the resolved {@link CompanyScope}, never from the request, and every
 * statement names it. The V57 policies narrow the same statements again in the database.
 */
@Service
public class PortalTripService {

    static final int MAX_DAYS = 90;
    static final int MAX_TRIPS = 200;

    private final DocumentDeliveryQueries queries;
    private final DocumentDeliveryRepository deliveries;
    private final DocumentDeliveryEvidenceRepository evidence;
    private final DocumentDeliveryViews views;
    private final DocumentEvidenceStore evidenceStore;
    private final TripRepository trips;
    private final PlanningRunRepository planningRuns;
    private final OriginLookupPort origins;
    private final TripViewAssembler assembler;
    private final Clock clock;
    private final OrderReferencePort orderReferencePort;
    private final CashOnDeliveryLookupPort cashOnDeliveryTerms;
    private final CodCollectionStore codCollections;
    private final LatestPositionPort positions;
    private final TripStartPolicy startPolicy;
    private final com.ebim.tms.shared.settings.CashOnDeliverySettingsPort codSettings;
    private final CodOwnerLedger codLedger;
    private final com.ebim.tms.planning.infrastructure.CollectionTaskStore collectionTasks;

    /** A vendor position older than this no longer counts as «the truck's GPS is reporting». */
    static final java.time.Duration GPS_FEED_FRESH = java.time.Duration.ofMinutes(30);

    @SuppressWarnings("java:S107")
    public PortalTripService(DocumentDeliveryQueries queries, DocumentDeliveryRepository deliveries,
            DocumentDeliveryEvidenceRepository evidence, DocumentDeliveryViews views,
            DocumentEvidenceStore evidenceStore, TripRepository trips, PlanningRunRepository planningRuns,
            OriginLookupPort origins, TripViewAssembler assembler, Clock clock, OrderReferencePort orderReferencePort,
            CashOnDeliveryLookupPort cashOnDeliveryTerms, CodCollectionStore codCollections,
            LatestPositionPort positions, TripStartPolicy startPolicy,
            com.ebim.tms.shared.settings.CashOnDeliverySettingsPort codSettings, CodOwnerLedger codLedger,
            com.ebim.tms.planning.infrastructure.CollectionTaskStore collectionTasks) {
        this.codSettings = codSettings;
        this.codLedger = codLedger;
        this.collectionTasks = collectionTasks;
        this.positions = positions;
        this.startPolicy = startPolicy;
        this.cashOnDeliveryTerms = cashOnDeliveryTerms;
        this.codCollections = codCollections;
        this.orderReferencePort = orderReferencePort;
        this.queries = queries;
        this.deliveries = deliveries;
        this.evidence = evidence;
        this.views = views;
        this.evidenceStore = evidenceStore;
        this.trips = trips;
        this.planningRuns = planningRuns;
        this.origins = origins;
        this.assembler = assembler;
        this.clock = clock;
    }

    /** The carrier this caller acts for, or a refusal: the portal is for carrier users only. */
    static UUID requireCarrier(CompanyScope scope) {
        if (!scope.isCarrierScoped()) {
            throw new AccessDeniedException("The carrier portal is for carrier users.");
        }
        return scope.carrierId();
    }

    @Transactional(readOnly = true)
    public List<PortalTripSummaryView> list(CompanyScope scope, int days, boolean pendingOnly) {
        UUID carrierId = requireCarrier(scope);
        if (days < 1 || days > MAX_DAYS) {
            throw new InvalidRequestException("days must be between 1 and " + MAX_DAYS + ".");
        }
        OffsetDateTime since = OffsetDateTime.now(clock).minusDays(days);
        // ADR-044: upcoming trips planned from the same window on, so a confirmed trip of yesterday that
        // never left still shows; one from last month does not.
        java.time.LocalDate sinceDay = since.atZoneSameInstant(scope.zoneId()).toLocalDate();
        List<PortalTripRow> rows = queries.carrierTrips(scope.companyId(), carrierId, scope.driverId(), since,
                sinceDay, pendingOnly, MAX_TRIPS);
        return summaries(scope, rows);
    }

    @Transactional(readOnly = true)
    public PortalTripDetailView detail(CompanyScope scope, UUID tripId) {
        PortalTripRow row = visibleTrip(scope, tripId);
        Trip trip = trips.findByIdAndCompanyId(tripId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found."));
        TripDetailView plan = assembler.toDetail(trip, scope.companyId());

        List<DocumentDelivery> tracked =
                deliveries.findByCompanyIdAndTripIdOrderByDocumentTypeAscDocumentNumberAsc(scope.companyId(), tripId);
        List<PortalDocumentView> documents = views.portalDocuments(scope.companyId(), tracked);
        DocumentDeliveryViews.OrderLinks links =
                views.orderLinks(scope.companyId(), tracked.stream().map(DocumentDelivery::id).toList());

        // A document is delivered where its orders go: the stop of the first of its orders' destinations.
        Map<UUID, UUID> destinationByOrder = plan.assignments().stream()
                .filter(assignment -> assignment.destinationId() != null)
                .collect(Collectors.toMap(TripAssignmentView::orderId, TripAssignmentView::destinationId,
                        (left, right) -> left));
        Map<UUID, TripStopView> stopByDestination = plan.stops().stream()
                .collect(Collectors.toMap(TripStopView::destinationId, stop -> stop, (left, right) -> left));

        Map<UUID, List<PortalDocumentView>> byStop = new LinkedHashMap<>();
        List<PortalDocumentView> unplaced = new ArrayList<>();
        for (PortalDocumentView document : documents) {
            TripStopView stop = links.orderIdsOf(document.id()).stream()
                    .map(destinationByOrder::get).filter(Objects::nonNull)
                    .map(stopByDestination::get).filter(Objects::nonNull)
                    .min(Comparator.comparingInt(TripStopView::sequence))
                    .orElse(null);
            if (stop == null) {
                unplaced.add(document);
            } else {
                byStop.computeIfAbsent(stop.id(), key -> new ArrayList<>()).add(document);
            }
        }

        // V70: the orders delivered at each stop, with what was recorded for them. An order is
        // delivered at the stop of its destination - the same rule TripDeliveryService enforces.
        Map<UUID, List<TripAssignmentView>> assignmentsByDestination = plan.assignments().stream()
                .filter(assignment -> assignment.destinationId() != null)
                .collect(Collectors.groupingBy(TripAssignmentView::destinationId, LinkedHashMap::new,
                        Collectors.toList()));
        // V75: the products of each order that travels whole, so a partial delivery can name them.
        Map<UUID, List<PortalStopOrderView.PortalOrderLineView>> linesByOrder = orderLinesOf(scope, plan);
        // V93 (ADR-041): what each order asks to be collected at the door, and what is already recorded.
        com.ebim.tms.shared.settings.CashOnDeliverySettingsPort.CashOnDeliverySettings cod =
                codSettings.cashOnDeliverySettings(scope.companyId());
        Map<UUID, PortalStopOrderView.PortalCashOnDeliveryView> codByOrder = cashOnDeliveryOf(scope, tripId, plan,
                cod.collectOnFailedDelivery());
        // V98 (ADR-046): the debts to collect at each stop, when the company collects without a delivery.
        Map<UUID, List<PortalStopOrderView.PortalCollectionTaskView>> tasksByStop = cod.collectWithoutDelivery()
                ? collectionTasksOf(scope, tripId) : Map.of();
        Map<String, OrderDeliveryView> deliveryByStopAndOrder = plan.deliveries().stream()
                .collect(Collectors.toMap(delivery -> delivery.tripStopId() + "|" + delivery.orderId(),
                        delivery -> delivery, (left, right) -> left));

        List<PortalStopView> stops = new ArrayList<>();
        plan.stops().stream().sorted(Comparator.comparingInt(TripStopView::sequence)).forEach(stop -> {
            List<PortalStopOrderView> orders = assignmentsByDestination
                    .getOrDefault(stop.destinationId(), List.of()).stream()
                    .map(assignment -> new PortalStopOrderView(assignment.orderId(), assignment.orderNumber(),
                            assignment.customerName(), assignment.assignedWeightKg(), assignment.assignedVolumeM3(),
                            assignment.assignedPallets(),
                            portalDelivery(deliveryByStopAndOrder.get(stop.id() + "|" + assignment.orderId())),
                            linesByOrder.getOrDefault(assignment.orderId(), List.of()),
                            codByOrder.get(assignment.orderId())))
                    .toList();
            stops.add(new PortalStopView(stop.id(), stop.sequence(), stop.destinationName(), stop.address(),
                    stop.contactName(), stop.contactPhone(), stop.deliveryInstructions(),
                    stop.latitude(), stop.longitude(), byStop.getOrDefault(stop.id(), List.of()),
                    stop.executionStatus(), stop.allowedExecutionTransitions(), stop.actualArrivalAt(),
                    stop.serviceStartedAt(), stop.actualDepartureAt(), orders,
                    tasksByStop.getOrDefault(stop.id(), List.of())));
        });
        if (!unplaced.isEmpty()) {
            stops.add(new PortalStopView(null, null, null, null, null, null, null, null, null, unplaced, null, null,
                    null, null, null, List.of()));
        }
        List<PortalIncidentView> incidents = plan.exceptions().stream()
                .map(exception -> new PortalIncidentView(exception.id(), exception.tripStopId(),
                        exception.stopSequence(), exception.exceptionType(), exception.status(),
                        exception.reportedAt(), exception.notes(), exception.resolvedAt(), exception.videoCount()))
                .toList();
        // ADR-037: a stop order the office changed after departure is news to the driver.
        PortalTripDetailView.RouteChange routeChange = trip.sequenceChangedAt() != null
                && trip.actualDepartureAt() != null && trip.sequenceChangedAt().isAfter(trip.actualDepartureAt())
                ? new PortalTripDetailView.RouteChange(trip.sequenceChangedAt(), trip.sequenceSource(),
                        trip.sequenceBaselineKm(), trip.sequenceResultKm())
                : null;
        // ADR-044: may the driver start it, and if not, why - only while it has not left.
        PortalTripDetailView.TripStart start = PortalTripSummaryView.Phase.of(trip.status())
                == PortalTripSummaryView.Phase.UPCOMING
                ? startPolicy.assess(scope, tripId, trip.vehicleId(), trip.driverId()).toView()
                : null;
        return new PortalTripDetailView(summaries(scope, List.of(row)).get(0), evidenceStore.isEnabled(), stops,
                incidents, routeChange, start);
    }

    /**
     * The cash-on-delivery block of each order of the trip that has terms (V93): one batched read of the
     * terms through the orders port, one read of the trip's collections. Collections of the order on
     * another trip count towards what is covered, so a second attempt does not ask for the money twice.
     */
    private Map<UUID, PortalStopOrderView.PortalCashOnDeliveryView> cashOnDeliveryOf(CompanyScope scope,
            UUID tripId, TripDetailView plan, boolean collectOnFailedDelivery) {
        Set<UUID> orderIds = plan.assignments().stream().map(TripAssignmentView::orderId).collect(Collectors.toSet());
        Map<UUID, CashOnDeliveryLookupPort.CashOnDeliveryTerms> terms =
                cashOnDeliveryTerms.termsOf(orderIds, scope.companyId());
        if (terms.isEmpty()) {
            return Map.of();
        }
        Map<UUID, List<CodCollectionStore.CollectionRow>> onTrip = codCollections.forTrip(scope.companyId(), tripId)
                .stream().filter(row -> row.orderId() != null)
                .collect(Collectors.groupingBy(CodCollectionStore.CollectionRow::orderId));
        Map<UUID, PortalStopOrderView.PortalCashOnDeliveryView> byOrder = new HashMap<>();
        // V98 (E12): covered on every trip as the office sees it - another carrier's earlier attempt included -
        // so the driver is never asked for money already paid. Split money / credit on this trip only.
        Map<UUID, java.math.BigDecimal> covered = codLedger.coveredByOrders(scope, terms.keySet(), tripId);
        terms.forEach((orderId, term) -> {
            List<CodCollectionStore.CollectionRow> here = onTrip.getOrDefault(orderId, List.of());
            java.math.BigDecimal coveredEverywhere = covered.getOrDefault(orderId, java.math.BigDecimal.ZERO);
            // Credit as recorded on this trip; paid is the rest of what is covered, so paid + credit is exact.
            java.math.BigDecimal credit = here.stream().filter(row -> !row.method().isMoney())
                    .map(CodCollectionStore.CollectionRow::amount).reduce(java.math.BigDecimal.ZERO,
                            java.math.BigDecimal::add);
            java.math.BigDecimal paid = coveredEverywhere.subtract(credit);
            java.math.BigDecimal remaining = term.amount().subtract(coveredEverywhere).max(java.math.BigDecimal.ZERO);
            byOrder.put(orderId, new PortalStopOrderView.PortalCashOnDeliveryView(term.currency(), term.amount(),
                    term.acceptedMethods(), paid, credit, remaining,
                    onTrip.getOrDefault(orderId, List.of()).stream()
                            .map(row -> new PortalStopOrderView.PortalCollectionView(row.id(), row.kind(),
                                    row.method(), row.amount(), row.reference(), row.collectedAt(), row.hasVoucher(),
                                    row.source()))
                            .toList(), collectOnFailedDelivery));
        });
        return byOrder;
    }

    /**
     * The open or settled collection tasks of the trip, per stop (V98, ADR-046), with what was covered on
     * every trip (owner level, {@link CodOwnerLedger}) and this trip's payments. Cancelled tasks are left out.
     */
    private Map<UUID, List<PortalStopOrderView.PortalCollectionTaskView>> collectionTasksOf(CompanyScope scope,
            UUID tripId) {
        List<com.ebim.tms.planning.infrastructure.CollectionTaskStore.TaskRow> assigned =
                collectionTasks.forTrip(scope.companyId(), tripId).stream().filter(task -> !task.cancelled()).toList();
        if (assigned.isEmpty()) {
            return Map.of();
        }
        Map<UUID, java.math.BigDecimal> covered = codLedger.coveredByTasks(scope,
                assigned.stream().map(com.ebim.tms.planning.infrastructure.CollectionTaskStore.TaskRow::id).toList(),
                tripId);
        Map<UUID, List<CodCollectionStore.CollectionRow>> onTrip = codCollections.forTrip(scope.companyId(), tripId)
                .stream().filter(CodCollectionStore.CollectionRow::isTask)
                .collect(Collectors.groupingBy(CodCollectionStore.CollectionRow::collectionTaskId));
        Map<UUID, List<PortalStopOrderView.PortalCollectionTaskView>> byStop = new LinkedHashMap<>();
        for (com.ebim.tms.planning.infrastructure.CollectionTaskStore.TaskRow task : assigned) {
            java.math.BigDecimal collected = covered.getOrDefault(task.id(), java.math.BigDecimal.ZERO);
            byStop.computeIfAbsent(task.tripStopId(), key -> new ArrayList<>())
                    .add(new PortalStopOrderView.PortalCollectionTaskView(task.id(), task.customerName(),
                            task.documentType(), task.documentNumber(), task.currency(), task.amount(),
                            task.acceptedMethods(), task.dueDate(), task.notes(), collected,
                            task.amount().subtract(collected).max(java.math.BigDecimal.ZERO),
                            CollectionTaskViews.statusOf(task.status(), task.amount(), collected),
                            onTrip.getOrDefault(task.id(), List.of()).stream()
                                    .map(row -> new PortalStopOrderView.PortalCollectionView(row.id(), row.kind(),
                                            row.method(), row.amount(), row.reference(), row.collectedAt(),
                                            row.hasVoucher(), row.source()))
                                    .toList()));
        }
        return byStop;
    }

    /**
     * The lines of the trip's whole-order assignments, one batched read. A share of a split order
     * has no per-line allocation, so it gets none and its refusal stays in kilos (V75).
     */
    private Map<UUID, List<PortalStopOrderView.PortalOrderLineView>> orderLinesOf(CompanyScope scope,
            TripDetailView plan) {
        Set<UUID> wholeOrders = plan.assignments().stream()
                .filter(TripAssignmentView::wholeOrder)
                .map(TripAssignmentView::orderId)
                .collect(Collectors.toSet());
        Map<UUID, List<PortalStopOrderView.PortalOrderLineView>> byOrder = new HashMap<>();
        orderReferencePort.lineReferencesOf(wholeOrders, scope.companyId()).forEach((orderId, lines) ->
                byOrder.put(orderId, lines.stream()
                        .map(line -> new PortalStopOrderView.PortalOrderLineView(line.id(), line.lineNumber(),
                                line.materialCode(), line.materialDescription(), line.quantity(), line.uom(),
                                line.unitWeightKg()))
                        .toList()));
        return byOrder;
    }

    /** The carrier's view of a recorded delivery: the office's row, without who in the office typed it. */
    private static PortalDeliveryView portalDelivery(OrderDeliveryView delivery) {
        if (delivery == null) {
            return null;
        }
        OrderDeliveryView.DeliveryQuantitiesView quantities = delivery.quantities();
        return new PortalDeliveryView(delivery.id(), delivery.result(), delivery.deliveredAt(),
                delivery.receiverName(), delivery.receiverDocument(), delivery.notes(), delivery.source(),
                delivery.recordedAt(), delivery.evidence().size(),
                quantities == null ? null : quantities.refusedWeightKg(),
                quantities == null ? null : quantities.refusedVolumeM3(),
                quantities == null ? null : quantities.refusedPallets(),
                delivery.lines().stream()
                        .filter(line -> line.quantityRefused().signum() > 0)
                        .map(line -> new PortalDeliveryView.RefusedLineView(line.orderLineId(), line.lineNumber(),
                                line.materialCode(), line.quantityRefused(), line.uom(), line.notes()))
                        .toList());
    }

    /** The bytes of one artefact of a document on a trip this carrier may see. */
    @Transactional(readOnly = true)
    public DeliveryEvidenceDownload download(CompanyScope scope, UUID tripId, UUID documentId, UUID evidenceId) {
        visibleTrip(scope, tripId);
        DocumentDelivery delivery = deliveries
                .findByCompanyIdAndTripIdOrderByDocumentTypeAscDocumentNumberAsc(scope.companyId(), tripId).stream()
                .filter(item -> item.documentId().equals(documentId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Document not found on this trip."));
        DocumentDeliveryEvidence artefact = evidence
                .findByIdAndCompanyIdAndDocumentDeliveryId(evidenceId, scope.companyId(), delivery.id())
                .orElseThrow(() -> new ResourceNotFoundException("Evidence not found on this document."));
        return downloadOf(evidenceStore, scope.companyId(), artefact);
    }

    PortalTripRow visibleTrip(CompanyScope scope, UUID tripId) {
        UUID carrierId = requireCarrier(scope);
        // One answer for "not yours", "not committed yet", "another driver's" (ADR-044) and "does not
        // exist": a carrier must not learn which shipment numbers belong to somebody else. This is the
        // choke point every portal read and write goes through, and the one place the driver narrows it.
        return queries.carrierTrip(scope.companyId(), carrierId, scope.driverId(), tripId)
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found."));
    }

    private List<PortalTripSummaryView> summaries(CompanyScope scope, List<PortalTripRow> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<UUID, DocumentDeliveryViews.Crew> crews = views.crews(scope.companyId(), rows);
        Set<UUID> runIds = rows.stream().map(PortalTripRow::planningRunId).collect(Collectors.toSet());
        Map<UUID, UUID> originByRun = planningRuns.findAllById(runIds).stream()
                .filter(run -> run.companyId().equals(scope.companyId()))
                .filter(run -> run.originId() != null)
                .collect(Collectors.toMap(PlanningRun::id, PlanningRun::originId, (left, right) -> left));
        Set<UUID> originIds = Set.copyOf(originByRun.values());
        List<UUID> onRoad = rows.stream().filter(row -> row.status() == com.ebim.tms.planning.domain.TripStatus.IN_TRANSIT)
                .map(PortalTripRow::tripId).toList();
        Map<UUID, ReportedPosition> latest = onRoad.isEmpty() ? Map.of()
                : positions.latestByTrip(scope.companyId(), onRoad);
        OffsetDateTime now = OffsetDateTime.now(clock);
        Map<UUID, MasterReference> originNames = originIds.isEmpty() ? Map.of()
                : origins.findAllInCompany(originIds, scope.companyId());

        return rows.stream().map(row -> {
            DocumentDeliveryViews.Crew crew = crews.get(row.tripId());
            UUID originId = originByRun.get(row.planningRunId());
            MasterReference origin = originId == null ? null : originNames.get(originId);
            return new PortalTripSummaryView(row.tripId(), row.shipmentNumber(), row.status(), row.planningDate(),
                    row.dispatchedAt(), origin == null ? null : origin.name(),
                    crew == null ? null : crew.plate(), crew == null ? null : crew.driverName(), row.stopCount(),
                    row.documentCount(), row.pendingCount(), row.deliveredCount(), row.rejectedCount(),
                    row.notDeliveredCount(), row.returnedCount(), row.orderCount(), row.recordedOrderCount(),
                    row.status() == com.ebim.tms.planning.domain.TripStatus.IN_TRANSIT
                            ? locationFeed(latest.get(row.tripId()), now) : null,
                    PortalTripSummaryView.Phase.of(row.status()), row.plannedDepartureAt());
        }).toList();
    }

    /** What the portal can say about who is reporting this trip's position (see {@link PortalTripSummaryView.LocationFeed}). */
    static PortalTripSummaryView.LocationFeed locationFeed(ReportedPosition latest, OffsetDateTime now) {
        if (latest == null) {
            return new PortalTripSummaryView.LocationFeed(false, null, null);
        }
        boolean device = isDeviceProvider(latest.provider());
        boolean fresh = latest.occurredAt() != null && !latest.occurredAt().isBefore(now.minus(GPS_FEED_FRESH));
        return new PortalTripSummaryView.LocationFeed(!device && fresh, latest.occurredAt(), device ? "DEVICE" : "GPS");
    }

    /** The driver's own phone: the web portal or the native app (PortalPositionService's provider slugs). */
    static boolean isDeviceProvider(String provider) {
        return PortalPositionService.PROVIDER.equals(provider) || PortalPositionService.ANDROID_PROVIDER.equals(provider);
    }

    static DeliveryEvidenceDownload downloadOf(DocumentEvidenceStore store, UUID companyId,
            DocumentDeliveryEvidence artefact) {
        StoredObjectContent content = store.open(companyId, artefact.storageKey());
        String name = artefact.originalFilename();
        if (name == null) {
            String extension = artefact.storageKey().substring(artefact.storageKey().lastIndexOf('.') + 1);
            name = artefact.evidenceType().name().toLowerCase(Locale.ROOT) + "-" + artefact.id() + "." + extension;
        }
        return new DeliveryEvidenceDownload(artefact.contentType(), name, content.sizeBytes(), content.stream());
    }
}
