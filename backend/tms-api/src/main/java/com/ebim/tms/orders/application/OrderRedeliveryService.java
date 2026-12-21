package com.ebim.tms.orders.application;

import com.ebim.tms.orders.application.port.OrderAttemptsQueriesPort;
import com.ebim.tms.orders.application.port.TransportOrderStorePort;
import com.ebim.tms.orders.domain.DeclaredTotals;
import com.ebim.tms.orders.domain.OrderLineInput;
import com.ebim.tms.orders.domain.OrderStatus;
import com.ebim.tms.orders.domain.SchedulingAssessment;
import com.ebim.tms.orders.domain.TransportOrder;
import com.ebim.tms.orders.domain.TransportOrderLine;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditAction;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.audit.AuditAggregateType;
import com.ebim.tms.shared.audit.AuditRecorder;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.reference.BusinessEventPublisher;
import com.ebim.tms.shared.reference.CashCollectionLookupPort;
import com.ebim.tms.shared.reference.DestinationLookupPort;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.OrderFulfillmentPort;
import com.ebim.tms.shared.reference.OrderFulfillmentPort.DeliveredLines;
import com.ebim.tms.shared.reference.OrderNotificationContactPort;
import com.ebim.tms.shared.reference.OriginLookupPort;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.settings.LoadGeometrySettings;
import com.ebim.tms.shared.settings.OrderRedeliverySettingsPort;
import com.ebim.tms.shared.settings.RedeliveryMode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * «Reeditar» (migration V95, ADR-043): a NEW order for what a failed or partial delivery still owes.
 *
 * <p>Why a new order and not the same one back in the pool (ADR-009's reopen): the original's document was
 * already prepared, dispatched and closed by the warehouse and the ERP, its service date is in the past (no
 * run would take it), a partial would be replanned in full (L1 of {@code SPLIT_ORDER_EXECUTION.md}), its
 * attempts would mix in one order and its cash on delivery would carry the full terms. The redelivery has
 * its own number, date, lines and terms; the original keeps its true outcome.
 *
 * <h2>The rules</h2>
 * <ul>
 *   <li>Only from {@code DELIVERY_FAILED} or {@code PARTIALLY_DELIVERED}, and not while the order has a live
 *       (non-cancelled) redelivery ({@code uq_transport_order_open_redelivery} beneath).</li>
 *   <li>Number {@code <root>-R<n>}: n counts the attempts of the chain rooted at the first order, so a
 *       redelivery of {@code PV-100-R1} is {@code PV-100-R2}, never {@code PV-100-R1-R1}.</li>
 *   <li>Lines: per line, ordered minus what every delivery handed over (the V75 line results). No line result
 *       and nothing handed over: the whole order. Something handed over without saying which products: refused,
 *       record the quantities first - what is owed per product would be a guess.</li>
 *   <li>Physical snapshot, unit figures, totals and geometry go through the same code an order is created
 *       with ({@link OrderLinePhysicalResolver}, {@link TransportOrder#applyLines}); a line keeps the block it
 *       was written with.</li>
 *   <li>Cash on delivery: the terms minus what was covered so far (money and credit, on every trip); nothing
 *       when that is zero or less.</li>
 *   <li>Created {@code READY_FOR_PLANNING} with the new date (released: the original was), audited on both
 *       orders, and announced as {@code ORDER_REDELIVERY_CREATED}.</li>
 * </ul>
 */
@Service
public class OrderRedeliveryService {

    private final TransportOrderStorePort transportOrderStore;
    private final OrderAttemptsReader attemptsReader;
    private final OrderAttemptsQueriesPort attemptsQueries;
    private final OrderFulfillmentPort fulfillmentPort;
    private final CashOnDeliveryService cashOnDeliveryService;
    private final CashCollectionLookupPort collections;
    private final OriginLookupPort originLookupPort;
    private final DestinationLookupPort destinationLookupPort;
    private final OrderLinePhysicalResolver physicalResolver;
    private final LoadGeometrySettings geometrySettings;
    private final OrderNotificationContactPort contacts;
    private final BusinessEventPublisher businessEvents;
    private final OrderSchedulingService schedulingService;
    private final OrderService orderService;
    private final AuditActorProvider auditActorProvider;
    private final AuditRecorder auditRecorder;
    private final OrderRedeliverySettingsPort redeliverySettings;

    @SuppressWarnings("java:S107")
    public OrderRedeliveryService(TransportOrderStorePort transportOrderStore,
            OrderAttemptsReader attemptsReader, OrderAttemptsQueriesPort attemptsQueries,
            OrderFulfillmentPort fulfillmentPort, CashOnDeliveryService cashOnDeliveryService,
            CashCollectionLookupPort collections, OriginLookupPort originLookupPort,
            DestinationLookupPort destinationLookupPort, OrderLinePhysicalResolver physicalResolver,
            LoadGeometrySettings geometrySettings, OrderNotificationContactPort contacts,
            BusinessEventPublisher businessEvents, OrderSchedulingService schedulingService,
            OrderService orderService, AuditActorProvider auditActorProvider, AuditRecorder auditRecorder,
            OrderRedeliverySettingsPort redeliverySettings) {
        this.redeliverySettings = redeliverySettings;
        this.transportOrderStore = transportOrderStore;
        this.attemptsReader = attemptsReader;
        this.attemptsQueries = attemptsQueries;
        this.fulfillmentPort = fulfillmentPort;
        this.cashOnDeliveryService = cashOnDeliveryService;
        this.collections = collections;
        this.originLookupPort = originLookupPort;
        this.destinationLookupPort = destinationLookupPort;
        this.physicalResolver = physicalResolver;
        this.geometrySettings = geometrySettings;
        this.contacts = contacts;
        this.businessEvents = businessEvents;
        this.schedulingService = schedulingService;
        this.orderService = orderService;
        this.auditActorProvider = auditActorProvider;
        this.auditRecorder = auditRecorder;
    }

    /** Where the pending lines came from. */
    public enum LinesSource {
        /** Ordered minus what the deliveries recorded per product. */
        DELIVERY_LINES,
        /** Nothing was handed over: the whole order. */
        FULL_ORDER,
        /** Refused: there is no line plan. */
        NONE
    }

    /** What «Reeditar» would create, for the drawer: the number, the pending lines and the cash balance. */
    @DeclaredNullability
    public record RedeliveryPreview(UUID orderId, String orderNumber, OrderStatus status, String nextOrderNumber,
            int attempt, boolean allowed, @Nullable String refusal, LinesSource linesSource, List<PendingLine> lines,
            @Nullable CashBalance cashOnDelivery, UUID originId, @Nullable String originCode,
            @Nullable String originName) {
    }

    /** One line of the original: ordered, delivered over every attempt, still owed. */
    @DeclaredNullability
    public record PendingLine(UUID lineId, int lineNumber, String materialCode, String materialDescription,
            String uom, BigDecimal ordered, BigDecimal delivered, BigDecimal pending) {
    }

    /** The original's terms, what was covered on every trip, and what the redelivery would ask for. */
    @DeclaredNullability
    public record CashBalance(String currency, BigDecimal terms, BigDecimal covered, BigDecimal balance) {
    }

    /** The company's mode, for the screens that choose between «Reabrir» and «Reeditar». */
    @DeclaredNullability
    public record RedeliveryModeView(RedeliveryMode redeliveryMode) {
    }

    @Transactional(readOnly = true)
    public RedeliveryModeView mode(CompanyScope scope) {
        return new RedeliveryModeView(redeliverySettings.redeliveryMode(scope.companyId()));
    }

    @Transactional(readOnly = true)
    public RedeliveryPreview preview(CompanyScope scope, UUID orderId) {
        TransportOrder order = transportOrderStore.findByIdAndCompanyId(orderId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));
        Plan plan = plan(scope, order);
        MasterReference origin = originLookupPort.findAllInCompany(Set.of(order.originId()), scope.companyId())
                .get(order.originId());
        return new RedeliveryPreview(order.id(), order.orderNumber(), order.status(), plan.number(), plan.attempt(),
                plan.refusal() == null, plan.refusal(), plan.source(), plan.lines(), plan.cash(), order.originId(),
                origin == null ? null : origin.code(), origin == null ? null : origin.name());
    }

    @Transactional
    public OrderDetailView create(CompanyScope scope, UUID orderId, RescheduleRequests.RedeliveryRequest request) {
        RescheduleRequests.Reason reason = RescheduleRequests.reason(request.reasonCode(), request.note());
        RescheduleRequests.requireNotPast(request.serviceDate(), scope.today());
        // The original's row lock: two «Reeditar» of one order serialise, and the second sees the first's child.
        TransportOrder original = transportOrderStore.findByIdAndCompanyIdForUpdate(orderId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));
        Plan plan = plan(scope, original);
        if (plan.refusal() != null) {
            throw new ConflictException(plan.refusal());
        }
        UUID originId = request.originId() == null ? original.originId() : request.originId();
        if (originLookupPort.findActiveInCompany(originId, scope.companyId()).isEmpty()) {
            throw new InvalidRequestException("originId does not reference an active origin in this company.");
        }
        if (destinationLookupPort.findActiveInCompany(original.destinationId(), scope.companyId()).isEmpty()) {
            throw new ConflictException("The destination of order " + original.orderNumber() + " is no longer active:"
                    + " reactivate it, or create a new order for another destination.");
        }

        UUID actorId = auditActorProvider.requireAppUserId();
        TransportOrder child = new TransportOrder(scope.companyId(), plan.number(), null, null, originId,
                original.destinationId(), original.customerName(), original.customerReference(),
                request.serviceDate(), original.priority(), original.requestedWindowStart(),
                original.requestedWindowEnd(), actorId);
        child.applyLines(plan.inputs(), plan.declared(), geometrySettings.referenceHeightOf(scope.companyId()), actorId);
        if (original.orderTypeId() != null) {
            child.assignOrderType(original.orderTypeId());
        }
        child.markAsRedeliveryOf(original, plan.attempt(), reason.code(), reason.note());
        // Released: the original was, and nothing a release judged about it changed but the day.
        child.markReadyForPlanning(actorId);
        TransportOrder saved;
        try {
            saved = transportOrderStore.saveAndFlush(child);
        } catch (DataIntegrityViolationException raced) {
            throw new ConflictException("Order " + original.orderNumber() + " was redelivered by someone else a moment"
                    + " ago. Reload and try again.");
        }

        contacts.copyContact(scope, original.id(), saved.id(), actorId);
        if (plan.cash() != null && plan.cash().balance().signum() > 0) {
            cashOnDeliveryService.find(scope, original.id()).ifPresent(terms -> cashOnDeliveryService.set(scope,
                    saved.id(), new CashOnDeliveryService.CashOnDeliveryRequest(terms.currency(), plan.cash().balance(),
                            terms.acceptedMethods().stream().map(Enum::name).toList(), terms.notes()),
                    CashOnDeliveryService.Source.OFFICE));
        }

        audit(scope, original, saved, plan, reason);
        businessEvents.publish(new BusinessEventPublisher.BusinessEvent(scope.companyId(), BusinessEventPublisher.ORDER,
                saved.id(), saved.orderNumber(), BusinessEventPublisher.ORDER_REDELIVERY_CREATED, OffsetDateTime.now()));
        return orderService.detailOf(scope, saved);
    }

    private void audit(CompanyScope scope, TransportOrder original, TransportOrder child, Plan plan,
            RescheduleRequests.Reason reason) {
        auditRecorder.record(scope, AuditAggregateType.TRANSPORT_ORDER, child.id(), AuditAction.CREATE,
                Map.of("orderNumber", child.orderNumber(), "redeliveryOf", original.orderNumber()));

        SchedulingAssessment assessment = schedulingService.assess(scope, child);
        Map<String, Object> released = new LinkedHashMap<>();
        released.put("orderNumber", child.orderNumber());
        released.put("eligibility", assessment.eligibility().name());
        released.put("redelivery", true);
        auditRecorder.record(scope, AuditAggregateType.TRANSPORT_ORDER, child.id(), AuditAction.ORDER_RELEASED, released);

        Map<String, Object> onChild = new LinkedHashMap<>();
        onChild.put("orderNumber", child.orderNumber());
        onChild.put("redeliveryOf", original.orderNumber());
        onChild.put("originalStatus", original.status().name());
        onChild.put("attempt", plan.attempt());
        onChild.put("serviceDate", child.serviceDate().toString());
        onChild.put("reasonCode", reason.code().name());
        onChild.put("linesSource", plan.source().name());
        if (reason.note() != null) {
            onChild.put("note", reason.note());
        }
        if (plan.cash() != null) {
            onChild.put("codBalance", plan.cash().balance().toPlainString());
        }
        auditRecorder.record(scope, AuditAggregateType.TRANSPORT_ORDER, child.id(), AuditAction.ORDER_REDELIVERY_CREATED,
                onChild);

        Map<String, Object> onOriginal = new LinkedHashMap<>();
        onOriginal.put("orderNumber", original.orderNumber());
        onOriginal.put("redeliveryOrderNumber", child.orderNumber());
        onOriginal.put("attempt", plan.attempt());
        onOriginal.put("reasonCode", reason.code().name());
        auditRecorder.record(scope, AuditAggregateType.TRANSPORT_ORDER, original.id(),
                AuditAction.ORDER_REDELIVERY_CREATED, onOriginal);
    }

    // --- the plan -----------------------------------------------------------------------------

    /** Everything «Reeditar» would write, or why it would not. */
    private record Plan(String refusal, String number, int attempt, LinesSource source, List<PendingLine> lines,
            List<OrderLineInput> inputs, DeclaredTotals declared, CashBalance cash) {
    }

    private Plan plan(CompanyScope scope, TransportOrder order) {
        UUID companyId = scope.companyId();
        UUID rootId = order.rootOrderId() != null ? order.rootOrderId() : order.id();
        int attempt = attemptsQueries.lastAttemptOf(companyId, rootId) + 1;
        String rootNumber = rootNumberOf(companyId, order, rootId);
        String number = rootNumber + "-R" + attempt;
        CashBalance cash = cashBalance(scope, order);

        String refusal = refusalOf(scope, order);
        if (refusal != null) {
            return new Plan(refusal, number, attempt, LinesSource.NONE, List.of(), List.of(), DeclaredTotals.none(),
                    cash);
        }

        DeliveredLines delivered = fulfillmentPort.deliveredByLine(order.id(), companyId);
        if (delivered.handedOverWithoutLines()) {
            return refused("Order " + order.orderNumber() + " was partly handed over without recording which products"
                    + " the customer received. Record the delivered quantity of each product first, so the"
                    + " redelivery carries exactly what is still owed.", number, attempt, cash);
        }
        List<TransportOrderLine> originalLines = order.lines();
        if (originalLines.isEmpty()) {
            if (order.status() == OrderStatus.PARTIALLY_DELIVERED) {
                return refused("Order " + order.orderNumber() + " has no lines, so what is still owed of a partial"
                        + " delivery cannot be told. Create the redelivery as a new order with the pending goods.",
                        number, attempt, cash);
            }
            DeclaredTotals declared = new DeclaredTotals(order.declaredWeightKg(), order.declaredVolumeM3(),
                    order.declaredPallets());
            return new Plan(null, number, attempt, LinesSource.FULL_ORDER, List.of(), List.of(), declared, cash);
        }

        List<PendingLine> pending = new ArrayList<>();
        List<OrderLineInput> raw = new ArrayList<>();
        List<TransportOrderLine> previous = new ArrayList<>();
        BigDecimal orderedQuantity = BigDecimal.ZERO;
        BigDecimal pendingQuantity = BigDecimal.ZERO;
        for (TransportOrderLine line : originalLines) {
            BigDecimal handed = delivered.deliveredByLine().getOrDefault(line.id(), BigDecimal.ZERO);
            BigDecimal owed = line.quantity().subtract(handed).max(BigDecimal.ZERO);
            pending.add(new PendingLine(line.id(), line.lineNumber(), line.materialCode(), line.materialDescription(),
                    line.uom(), line.quantity(), handed, owed));
            orderedQuantity = orderedQuantity.add(line.quantity());
            if (owed.signum() > 0) {
                pendingQuantity = pendingQuantity.add(owed);
                raw.add(new OrderLineInput(line.materialCode(), line.materialDescription(), owed, line.uom(),
                        line.unitWeightKg(), line.unitVolumeM3(), share(line.palletQuantity(), owed, line.quantity())));
                previous.add(line);
            }
        }
        if (raw.isEmpty()) {
            return refused("Every product of order " + order.orderNumber() + " has been delivered: there is nothing"
                    + " left to redeliver.", number, attempt, cash);
        }

        BigDecimal ratio = orderedQuantity.signum() == 0 ? BigDecimal.ONE
                : pendingQuantity.divide(orderedQuantity, 8, RoundingMode.HALF_UP);
        DeclaredTotals declared = new DeclaredTotals(
                declaredFor(raw, OrderLineInput::lineWeightKg, order.declaredWeightKg(), ratio, 3),
                declaredFor(raw, OrderLineInput::lineVolumeM3, order.declaredVolumeM3(), ratio, 4),
                declaredFor(raw, OrderLineInput::palletQuantity, order.declaredPallets(), ratio, 2));
        // The same copy rule an order is written with: a line keeps the block (and its source and profile
        // version) the original line carried, because it names the same material at the same position.
        List<OrderLineInput> inputs = physicalResolver.resolve(companyId, raw, declared, previous);
        boolean anyHandedOver = pending.stream().anyMatch(line -> line.delivered().signum() > 0);
        LinesSource source = anyHandedOver ? LinesSource.DELIVERY_LINES : LinesSource.FULL_ORDER;
        return new Plan(null, number, attempt, source, pending, inputs, declared, cash);
    }

    private static Plan refused(String refusal, String number, int attempt, CashBalance cash) {
        return new Plan(refusal, number, attempt, LinesSource.NONE, List.of(), List.of(), DeclaredTotals.none(), cash);
    }

    private String refusalOf(CompanyScope scope, TransportOrder order) {
        if (!order.status().isReopenable()) {
            return "Only an order that came back short (failed or partially delivered) can be redelivered; order "
                    + order.orderNumber() + " is " + order.status() + ".";
        }
        OrderAttempts.OrderLink live = attemptsReader.of(scope.companyId(), order).redeliveredBy();
        if (live != null) {
            return "Order " + order.orderNumber() + " is already being redelivered as " + live.orderNumber()
                    + ". Cancel " + live.orderNumber() + " first to create another redelivery.";
        }
        return null;
    }

    private String rootNumberOf(UUID companyId, TransportOrder order, UUID rootId) {
        if (rootId.equals(order.id())) {
            return order.orderNumber();
        }
        OrderAttemptsQueriesPort.ChainRow root = attemptsQueries.byIds(companyId, Set.of(rootId)).get(rootId);
        return root == null ? order.orderNumber() : root.orderNumber();
    }

    private CashBalance cashBalance(CompanyScope scope, TransportOrder order) {
        return cashOnDeliveryService.find(scope, order.id())
                .map(terms -> {
                    BigDecimal covered = collections.coveredFor(order.id(), scope.companyId());
                    BigDecimal balance = terms.amount().subtract(covered).max(BigDecimal.ZERO)
                            .setScale(2, RoundingMode.HALF_UP);
                    return new CashBalance(terms.currency(), terms.amount(), covered, balance);
                })
                .orElse(null);
    }

    /** The pallets of a line, in proportion to the part of it still owed. */
    private static BigDecimal share(BigDecimal linePallets, BigDecimal owed, BigDecimal ordered) {
        if (linePallets == null || ordered.signum() == 0) {
            return linePallets;
        }
        return linePallets.multiply(owed).divide(ordered, 2, RoundingMode.HALF_UP);
    }

    /**
     * A declared figure for the redelivery: only where no pending line carries the measure itself (the lines
     * win otherwise - {@code OrderTotals}), as the original's declared figure in proportion to the quantity
     * still owed.
     */
    private static BigDecimal declaredFor(List<OrderLineInput> lines, Function<OrderLineInput, BigDecimal> measure,
            BigDecimal declared, BigDecimal ratio, int scale) {
        boolean measured = lines.stream().map(measure).anyMatch(java.util.Objects::nonNull);
        if (measured || declared == null) {
            return null;
        }
        return declared.multiply(ratio).setScale(scale, RoundingMode.HALF_UP);
    }
}
