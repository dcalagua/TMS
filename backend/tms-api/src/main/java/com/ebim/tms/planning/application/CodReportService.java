package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.CodViews.CollectionView;
import com.ebim.tms.planning.application.CodViews.HandInView;
import com.ebim.tms.planning.application.CodViews.HandoverSummaryView;
import com.ebim.tms.planning.application.CodViews.HandoverView;
import com.ebim.tms.planning.application.CodViews.MethodsView;
import com.ebim.tms.planning.application.CodViews.OrderView;
import com.ebim.tms.planning.application.CodViews.ReportView;
import com.ebim.tms.planning.application.CodViews.TotalView;
import com.ebim.tms.planning.application.CodViews.TripRowView;
import com.ebim.tms.planning.domain.DeliveryResult;
import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.planning.infrastructure.CodCollectionStore;
import com.ebim.tms.planning.infrastructure.CodCollectionStore.CollectionRow;
import com.ebim.tms.planning.infrastructure.CodCollectionStore.HandoverRow;
import com.ebim.tms.planning.infrastructure.CodCollectionStore.OrderRow;
import com.ebim.tms.planning.infrastructure.CodCollectionStore.TripRow;
import com.ebim.tms.planning.infrastructure.TripRepository;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.io.DelimitedTextWriter;
import com.ebim.tms.shared.reference.CarrierLookupPort;
import com.ebim.tms.shared.reference.CashOnDeliveryLookupPort;
import com.ebim.tms.shared.reference.CashOnDeliveryLookupPort.CashOnDeliveryTerms;
import com.ebim.tms.shared.reference.DriverLookupPort;
import com.ebim.tms.shared.reference.DriverReference;
import com.ebim.tms.shared.reference.OrderReferencePort;
import com.ebim.tms.shared.reference.OrderReferencePort.OrderCostReference;
import com.ebim.tms.shared.security.CompanyScope;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * «Cobranza en ruta» (V93, ADR-041 section 4): expected against collected per trip, driver and day, the
 * driver's cash hand-over, and the export the ERP books from. Read-only; the writes are
 * {@link CodCollectionService}'s.
 *
 * <p>Two grouped statements for the range ({@link CodCollectionStore#tripRows}), plus the driver and
 * carrier names in one batched lookup each. The range is the KPI report's ({@link KpiRange}).
 */
@Service
public class CodReportService {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    private final CodCollectionStore store;
    private final TripRepository trips;
    private final TripViewAssembler assembler;
    private final CashOnDeliveryLookupPort terms;
    private final OrderReferencePort orders;
    private final DriverLookupPort drivers;
    private final CarrierLookupPort carriers;
    private final AuditActorProvider actors;

    @SuppressWarnings("java:S107")
    public CodReportService(CodCollectionStore store, TripRepository trips, TripViewAssembler assembler,
            CashOnDeliveryLookupPort terms, OrderReferencePort orders, DriverLookupPort drivers,
            CarrierLookupPort carriers, AuditActorProvider actors) {
        this.store = store;
        this.trips = trips;
        this.assembler = assembler;
        this.terms = terms;
        this.orders = orders;
        this.drivers = drivers;
        this.carriers = carriers;
        this.actors = actors;
    }

    @Transactional(readOnly = true)
    public ReportView report(CompanyScope scope, KpiFilter filter, UUID carrierId, UUID driverId) {
        KpiRange range = KpiRange.of(scope, filter);
        List<TripRow> rows = store.tripRows(scope.companyId(), range.from(), range.to(), carrierId, driverId);
        Map<UUID, String> driverNames = driverNames(scope, rows.stream().map(TripRow::driverId));
        Map<UUID, String> carrierNames = carrierNames(scope, rows.stream().map(TripRow::carrierId));
        List<TripRowView> views = rows.stream().map(row -> toView(row, driverNames, carrierNames)).toList();
        return new ReportView(range.from(), range.to(), views, totals(views));
    }

    static TripRowView toView(TripRow row, Map<UUID, String> driverNames, Map<UUID, String> carrierNames) {
        BigDecimal covered = row.paid().add(row.credit());
        return new TripRowView(row.tripId(), row.shipmentNumber(), row.planningDate(), row.tripStatus(),
                row.driverId(), driverNames.get(row.driverId()), row.carrierId(), carrierNames.get(row.carrierId()),
                row.currency(), row.ordersWithTerms(), row.ordersDue(), row.due(), row.pending(),
                new MethodsView(row.cash(), row.transfer(), row.wallet(), row.cheque(), row.credit()),
                row.paid(), row.credit(), covered, covered.subtract(row.due()), row.handedIn(),
                row.handoverId() == null ? null
                        : new HandoverSummaryView(row.handoverId(), row.handoverStatus(), row.handedAmount(),
                                row.handoverDifference()));
    }

    /** Per currency: sums, and how many trips still owe a count or show a difference. */
    static List<TotalView> totals(List<TripRowView> rows) {
        Map<String, List<TripRowView>> byCurrency = rows.stream()
                .collect(Collectors.groupingBy(TripRowView::currency, TreeMap::new, Collectors.toList()));
        List<TotalView> totals = new ArrayList<>();
        byCurrency.forEach((currency, group) -> totals.add(new TotalView(currency, group.size(),
                sum(group, TripRowView::due), sum(group, TripRowView::pending), sum(group, TripRowView::paid),
                sum(group, TripRowView::credit), sum(group, TripRowView::difference), sum(group, TripRowView::toHandIn),
                group.stream().filter(row -> row.handover() != null && "CONFIRMED".equals(row.handover().status()))
                        .map(row -> row.handover().handedAmount()).reduce(BigDecimal.ZERO, BigDecimal::add),
                group.stream().filter(row -> row.handover() != null && "PENDING".equals(row.handover().status()))
                        .count(),
                group.stream().filter(row -> row.handover() == null && row.toHandIn().signum() > 0).count(),
                group.stream().filter(row -> row.difference().signum() != 0).count())));
        return totals;
    }

    /** One trip: every order with terms or collections, its payments, and the hand-over per currency. */
    @Transactional(readOnly = true)
    public CodViews.TripDetailView trip(CompanyScope scope, UUID tripId) {
        UUID companyId = scope.companyId();
        Trip trip = trips.findByIdAndCompanyId(tripId, companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found."));
        TripDetailView plan = assembler.toDetail(trip, companyId);
        List<CollectionRow> collections = store.forTrip(companyId, tripId);

        Set<UUID> orderIds = new LinkedHashSet<>();
        plan.assignments().forEach(assignment -> orderIds.add(assignment.orderId()));
        collections.forEach(row -> orderIds.add(row.orderId()));
        Map<UUID, CashOnDeliveryTerms> termsByOrder = terms.termsOf(orderIds, companyId);
        Map<UUID, TripAssignmentView> assignmentByOrder = plan.assignments().stream()
                .collect(Collectors.toMap(TripAssignmentView::orderId, Function.identity(), (left, right) -> left));
        Map<UUID, OrderDeliveryView> deliveryByOrder = plan.deliveries().stream()
                .collect(Collectors.toMap(OrderDeliveryView::orderId, Function.identity(), (left, right) -> left));
        Map<UUID, TripStopView> stopByDestination = plan.stops().stream()
                .collect(Collectors.toMap(TripStopView::destinationId, Function.identity(), (left, right) -> left));
        Map<UUID, List<CollectionRow>> collectionsByOrder = collections.stream()
                .collect(Collectors.groupingBy(CollectionRow::orderId));

        Set<UUID> unknown = new HashSet<>(collectionsByOrder.keySet());
        unknown.removeAll(assignmentByOrder.keySet());
        Map<UUID, OrderCostReference> removed = unknown.isEmpty() ? Map.of() : orders.costReferencesOf(unknown, companyId);

        List<OrderView> orderViews = new ArrayList<>();
        for (UUID orderId : orderIds) {
            CashOnDeliveryTerms term = termsByOrder.get(orderId);
            List<CollectionRow> rows = collectionsByOrder.getOrDefault(orderId, List.of());
            if (term == null && rows.isEmpty()) {
                continue;
            }
            TripAssignmentView assignment = assignmentByOrder.get(orderId);
            OrderDeliveryView delivery = deliveryByOrder.get(orderId);
            TripStopView stop = assignment == null ? null : stopByDestination.get(assignment.destinationId());
            OrderCostReference reference = removed.get(orderId);
            BigDecimal paid = rows.stream().filter(row -> row.method().isMoney()).map(CollectionRow::amount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal credit = rows.stream().filter(row -> !row.method().isMoney()).map(CollectionRow::amount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            boolean handedOver = delivery != null
                    && (delivery.result() == DeliveryResult.DELIVERED || delivery.result() == DeliveryResult.PARTIAL);
            BigDecimal expected = term == null ? null : term.amount();
            orderViews.add(new OrderView(orderId,
                    assignment != null ? assignment.orderNumber() : reference == null ? null : reference.orderNumber(),
                    assignment != null ? assignment.customerName() : reference == null ? null : reference.customerName(),
                    assignment == null ? null : assignment.destinationName(),
                    delivery != null ? delivery.tripStopId() : stop == null ? null : stop.id(),
                    delivery != null ? delivery.stopSequence() : stop == null ? null : stop.sequence(),
                    delivery == null || delivery.result() == null ? null : delivery.result().name(),
                    term != null ? term.currency() : rows.get(0).currency(),
                    expected, term == null ? List.of() : term.acceptedMethods(), paid, credit,
                    handedOver ? paid.add(credit).subtract(expected == null ? BigDecimal.ZERO : expected) : null,
                    rows.stream().map(CodReportService::toView).toList()));
        }
        orderViews.sort(Comparator.comparing((OrderView view) -> view.stopSequence() == null ? Integer.MAX_VALUE
                : view.stopSequence()).thenComparing(view -> view.orderNumber() == null ? "" : view.orderNumber()));

        UUID actor = actors.current().map(found -> found.appUserId()).orElse(null);
        Map<String, List<HandoverRow>> handoversByCurrency = store.handoversOfTrip(companyId, tripId).stream()
                .collect(Collectors.groupingBy(HandoverRow::currency, LinkedHashMap::new, Collectors.toList()));
        Set<String> currencies = new java.util.TreeSet<>(handoversByCurrency.keySet());
        orderViews.forEach(view -> currencies.add(view.currency()));
        List<HandInView> handIn = new ArrayList<>();
        for (String currency : currencies) {
            List<HandoverRow> history = handoversByCurrency.getOrDefault(currency, List.of());
            HandoverRow live = history.stream().filter(row -> !"REJECTED".equals(row.status())).findFirst()
                    .orElse(null);
            handIn.add(new HandInView(currency, store.handedInNet(companyId, tripId, currency).max(BigDecimal.ZERO),
                    live == null ? null : toView(live, actor),
                    history.stream().filter(row -> "REJECTED".equals(row.status())).map(row -> toView(row, actor))
                            .toList()));
        }

        TripView view = plan.trip();
        UUID carrierId = view.carrierId() != null ? view.carrierId() : trip.acceptedCarrierId();
        String carrierName = view.carrierName() != null ? view.carrierName()
                : carrierNames(scope, java.util.stream.Stream.of(carrierId)).get(carrierId);
        return new CodViews.TripDetailView(trip.id(), trip.shipmentNumber(), trip.planningDate(), trip.status().name(),
                view.driverId(), view.driverName(), carrierId, carrierName, orderViews, handIn);
    }

    /**
     * The export the ERP books from: one row per order and trip, with what was expected and what was
     * collected by method. CSV; the screen hands it over as Excel ({@code saveCsvAsExcel}). Headers are
     * the field names, untranslated, as every TMS export's.
     */
    @Transactional(readOnly = true)
    public KpiExportFile export(CompanyScope scope, KpiFilter filter, UUID carrierId, UUID driverId) {
        KpiRange range = KpiRange.of(scope, filter);
        UUID companyId = scope.companyId();
        List<OrderRow> rows = store.orderRows(companyId, range.from(), range.to(), carrierId, driverId, null);
        Map<UUID, String> driverNames = driverNames(scope, rows.stream().map(OrderRow::driverId));
        Map<UUID, String> carrierNames = carrierNames(scope, rows.stream().map(OrderRow::carrierId));
        Map<UUID, OrderCostReference> references = new HashMap<>();
        List<UUID> orderIds = rows.stream().map(OrderRow::orderId).distinct().toList();
        for (int from = 0; from < orderIds.size(); from += 2000) {
            references.putAll(orders.costReferencesOf(
                    new HashSet<>(orderIds.subList(from, Math.min(orderIds.size(), from + 2000))), companyId));
        }
        List<String> header = List.of("planningDate", "shipmentNumber", "driver", "carrier", "orderNumber",
                "customerReference", "customerName", "deliveryResult", "currency", "expected", "cash", "transfer",
                "yapePlin", "check", "credit", "paid", "covered", "difference", "references", "lastCollectedAt");
        List<List<String>> lines = new ArrayList<>();
        for (OrderRow row : rows) {
            OrderCostReference reference = references.get(row.orderId());
            BigDecimal paid = row.cash().add(row.transfer()).add(row.wallet()).add(row.cheque());
            BigDecimal covered = paid.add(row.credit());
            boolean handedOver = "DELIVERED".equals(row.deliveryResult()) || "PARTIAL".equals(row.deliveryResult());
            BigDecimal difference = handedOver && row.expected() != null ? covered.subtract(row.expected()) : null;
            lines.add(java.util.Arrays.asList(String.valueOf(row.planningDate()), row.shipmentNumber(),
                    driverNames.get(row.driverId()), carrierNames.get(row.carrierId()),
                    reference == null ? null : reference.orderNumber(),
                    reference == null ? null : reference.customerReference(),
                    reference == null ? null : reference.customerName(), row.deliveryResult(), row.currency(),
                    plain(row.expected()), plain(row.cash()), plain(row.transfer()), plain(row.wallet()),
                    plain(row.cheque()), plain(row.credit()), plain(paid), plain(covered), plain(difference),
                    row.references(), row.lastCollectedAt() == null ? null : DATE_TIME.format(row.lastCollectedAt())));
        }
        return new KpiExportFile("tms-cobranza-" + range.from() + "-to-" + range.to() + ".csv",
                DelimitedTextWriter.write(header, lines));
    }

    private static String plain(BigDecimal amount) {
        return amount == null ? null : amount.toPlainString();
    }

    private static CollectionView toView(CollectionRow row) {
        return new CollectionView(row.id(), row.kind(), row.method(), row.currency(), row.amount(), row.reference(),
                row.notes(), row.reason(), row.collectedAt(), row.source(), row.hasVoucher());
    }

    private static HandoverView toView(HandoverRow row, UUID actor) {
        return new HandoverView(row.id(), row.currency(), row.expectedAmount(), row.handedAmount(), row.difference(),
                row.status(), row.notes(), row.recordedAt(), actor != null && actor.equals(row.recordedBy()),
                row.confirmedAt(), row.rejectedAt(), row.rejectionReason(), row.version());
    }

    private Map<UUID, String> driverNames(CompanyScope scope, java.util.stream.Stream<UUID> ids) {
        Set<UUID> wanted = ids.filter(Objects::nonNull).collect(Collectors.toSet());
        if (wanted.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> names = new HashMap<>();
        drivers.findAllInCompany(wanted, scope.companyId()).forEach((id, driver) -> names.put(id, nameOf(driver)));
        return names;
    }

    private Map<UUID, String> carrierNames(CompanyScope scope, java.util.stream.Stream<UUID> ids) {
        Set<UUID> wanted = ids.filter(Objects::nonNull).collect(Collectors.toSet());
        if (wanted.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> names = new HashMap<>();
        carriers.findAllInCompany(wanted, scope.companyId()).forEach((id, carrier) -> names.put(id, carrier.name()));
        return names;
    }

    private static String nameOf(DriverReference driver) {
        return driver.fullName();
    }

    private static BigDecimal sum(List<TripRowView> rows, Function<TripRowView, BigDecimal> field) {
        return rows.stream().map(field).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
