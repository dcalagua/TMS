package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.PortalCashSummaryView.ByMethod;
import com.ebim.tms.planning.application.PortalCashSummaryView.CurrencyTotal;
import com.ebim.tms.planning.application.PortalCashSummaryView.Handover;
import com.ebim.tms.planning.application.PortalCashSummaryView.HandoverState;
import com.ebim.tms.planning.application.PortalCashSummaryView.Item;
import com.ebim.tms.planning.application.PortalCashSummaryView.ItemKind;
import com.ebim.tms.planning.application.PortalCashSummaryView.Payment;
import com.ebim.tms.planning.application.PortalCashSummaryView.StopCash;
import com.ebim.tms.planning.application.PortalCashSummaryView.TripCash;
import com.ebim.tms.planning.application.PortalCashSummaryView.TripCurrency;
import com.ebim.tms.planning.application.port.CodCollectionStorePort;
import com.ebim.tms.planning.application.port.CodCollectionStorePort.CollectionRow;
import com.ebim.tms.planning.application.port.CodCollectionStorePort.HandoverRow;
import com.ebim.tms.planning.application.port.CollectionTaskStorePort;
import com.ebim.tms.planning.application.port.CollectionTaskStorePort.TaskRow;
import com.ebim.tms.planning.application.port.PortalCashQueriesPort;
import com.ebim.tms.planning.application.port.TripStorePort;
import com.ebim.tms.planning.domain.DeliveryResult;
import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.shared.reference.CashOnDeliveryLookupPort;
import com.ebim.tms.shared.reference.CashOnDeliveryLookupPort.CashOnDeliveryTerms;
import com.ebim.tms.shared.reference.CashPaymentMethod;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.settings.CashOnDeliverySettingsPort;
import com.ebim.tms.shared.settings.CashOnDeliverySettingsPort.CashOnDeliverySettings;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * «Mi caja» (V98, ADR-046, plan item 2.3): the driver's own cash for a day - or, for a carrier operator, the
 * carrier's - read from the same ledger as the office's «Cobranza en ruta».
 *
 * <p>Scope: a driver ({@code CARRIER_DRIVER}) sees the trips assigned to them; an operator every trip of the
 * carrier (in Java and, through {@code tms.current_carrier_id()} / {@code tms.current_driver_id()}, in RLS).
 * "Still to collect" counts what was covered on every trip as the office sees it ({@link CodOwnerLedger}), so
 * a payment taken on an earlier attempt by another carrier is not asked for again.
 */
@Service
public class PortalCashSummaryService {

    private final PortalCashQueriesPort queries;
    private final TripStorePort trips;
    private final TripViewAssembler assembler;
    private final CodCollectionStorePort collections;
    private final CollectionTaskStorePort tasks;
    private final CashOnDeliveryLookupPort terms;
    private final CashOnDeliverySettingsPort settings;
    private final CodOwnerLedger ledger;

    @SuppressWarnings("java:S107")
    public PortalCashSummaryService(PortalCashQueriesPort queries, TripStorePort trips, TripViewAssembler assembler,
            CodCollectionStorePort collections, CollectionTaskStorePort tasks, CashOnDeliveryLookupPort terms,
            CashOnDeliverySettingsPort settings, CodOwnerLedger ledger) {
        this.queries = queries;
        this.trips = trips;
        this.assembler = assembler;
        this.collections = collections;
        this.tasks = tasks;
        this.terms = terms;
        this.settings = settings;
        this.ledger = ledger;
    }

    @Transactional(readOnly = true)
    public PortalCashSummaryView summary(CompanyScope scope, LocalDate date) {
        UUID carrierId = PortalTripService.requireCarrier(scope);
        LocalDate day = date == null ? scope.today() : date;
        CashOnDeliverySettings cod = settings.cashOnDeliverySettings(scope.companyId());
        List<TripCash> tripViews = new ArrayList<>();
        Map<String, Totals> totals = new TreeMap<>();
        for (UUID tripId : queries.tripsOfDay(scope.companyId(), carrierId, scope.driverId(), day,
                scope.zoneId().getId())) {
            trips.findByIdAndCompanyId(tripId, scope.companyId())
                    .ifPresent(trip -> tripViews.add(trip(scope, trip, cod, totals)));
        }
        List<CurrencyTotal> currencyTotals = totals.entrySet().stream()
                .map(entry -> entry.getValue().toView(entry.getKey())).toList();
        return new PortalCashSummaryView(day,
                scope.isDriverScoped() ? PortalCashSummaryView.Scope.DRIVER : PortalCashSummaryView.Scope.CARRIER,
                currencyTotals, tripViews);
    }

    private TripCash trip(CompanyScope scope, Trip trip, CashOnDeliverySettings cod, Map<String, Totals> totals) {
        UUID companyId = scope.companyId();
        TripDetailView plan = assembler.toDetail(trip, companyId);
        List<CollectionRow> rows = collections.forTrip(companyId, trip.id());

        Set<UUID> orderIds = plan.assignments().stream().map(TripAssignmentView::orderId).collect(Collectors.toSet());
        Map<UUID, CashOnDeliveryTerms> termsByOrder = terms.termsOf(orderIds, companyId);
        Map<UUID, BigDecimal> coveredOrders = ledger.coveredByOrders(scope, termsByOrder.keySet(), trip.id());
        List<TaskRow> taskRows = cod.collectWithoutDelivery()
                ? tasks.forTrip(companyId, trip.id()).stream().filter(task -> !task.cancelled()).toList() : List.of();
        Map<UUID, BigDecimal> coveredTasks = ledger.coveredByTasks(scope,
                taskRows.stream().map(TaskRow::id).toList(), trip.id());
        Map<String, OrderDeliveryView> deliveryByStopAndOrder = plan.deliveries().stream()
                .collect(Collectors.toMap(delivery -> delivery.tripStopId() + "|" + delivery.orderId(),
                        Function.identity(), (left, right) -> left));
        Map<UUID, List<CollectionRow>> byOrder = rows.stream().filter(row -> row.orderId() != null)
                .collect(Collectors.groupingBy(CollectionRow::orderId));
        Map<UUID, List<CollectionRow>> byTask = rows.stream().filter(CollectionRow::isTask)
                .collect(Collectors.groupingBy(CollectionRow::collectionTaskId));
        Map<UUID, List<TaskRow>> tasksByStop = taskRows.stream().collect(Collectors.groupingBy(TaskRow::tripStopId));
        Map<UUID, List<TripAssignmentView>> assignmentsByDestination = plan.assignments().stream()
                .filter(assignment -> assignment.destinationId() != null)
                .collect(Collectors.groupingBy(TripAssignmentView::destinationId, LinkedHashMap::new,
                        Collectors.toList()));

        Map<String, BigDecimal> stillByCurrency = new TreeMap<>();
        List<StopCash> stops = new ArrayList<>();
        for (TripStopView stop : plan.stops().stream().sorted(Comparator.comparingInt(TripStopView::sequence))
                .toList()) {
            List<Item> items = new ArrayList<>();
            for (TripAssignmentView assignment : assignmentsByDestination.getOrDefault(stop.destinationId(), List.of())) {
                CashOnDeliveryTerms term = termsByOrder.get(assignment.orderId());
                if (term == null) {
                    continue;
                }
                OrderDeliveryView delivery = deliveryByStopAndOrder.get(stop.id() + "|" + assignment.orderId());
                DeliveryResult result = delivery == null ? null : delivery.result();
                boolean collectable = result == null || result == DeliveryResult.DELIVERED
                        || result == DeliveryResult.PARTIAL
                        || (result == DeliveryResult.FAILED && cod.collectOnFailedDelivery());
                BigDecimal covered = coveredOrders.getOrDefault(assignment.orderId(), BigDecimal.ZERO);
                BigDecimal remaining = collectable ? term.amount().subtract(covered).max(BigDecimal.ZERO)
                        : BigDecimal.ZERO;
                List<CollectionRow> here = byOrder.getOrDefault(assignment.orderId(), List.of());
                stillByCurrency.merge(term.currency(), remaining, BigDecimal::add);
                items.add(new Item(ItemKind.ORDER, assignment.orderId(), assignment.orderNumber(),
                        assignment.customerName(), term.currency(), term.amount(), net(here), remaining, result,
                        payments(here)));
            }
            for (TaskRow task : tasksByStop.getOrDefault(stop.id(), List.of())) {
                BigDecimal covered = coveredTasks.getOrDefault(task.id(), BigDecimal.ZERO);
                BigDecimal remaining = task.amount().subtract(covered).max(BigDecimal.ZERO);
                List<CollectionRow> here = byTask.getOrDefault(task.id(), List.of());
                stillByCurrency.merge(task.currency(), remaining, BigDecimal::add);
                items.add(new Item(ItemKind.TASK, task.id(), task.documentNumber(), task.customerName(),
                        task.currency(), task.amount(), net(here), remaining, null, payments(here)));
            }
            if (!items.isEmpty()) {
                stops.add(new StopCash(stop.id(), stop.sequence(), stop.destinationName(), items));
            }
        }

        Set<String> currencies = new TreeSet<>(stillByCurrency.keySet());
        rows.forEach(row -> currencies.add(row.currency()));
        List<TripCurrency> tripCurrencies = new ArrayList<>();
        for (String currency : currencies) {
            List<CollectionRow> inCurrency = rows.stream().filter(row -> currency.equals(row.currency())).toList();
            ByMethod byMethod = byMethod(inCurrency);
            BigDecimal credit = byMethod.credit();
            BigDecimal paid = byMethod.cash().add(byMethod.transfer()).add(byMethod.yapePlin()).add(byMethod.check());
            BigDecimal toHandIn = byMethod.cash().add(byMethod.check()).max(BigDecimal.ZERO);
            List<HandoverRow> live = collections.liveHandovers(companyId, trip.id(), currency);
            BigDecimal confirmedExpected = live.stream().filter(row -> "CONFIRMED".equals(row.status()))
                    .map(HandoverRow::expectedAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal confirmedHanded = live.stream().filter(row -> "CONFIRMED".equals(row.status()))
                    .map(HandoverRow::handedAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal allExpected = live.stream().map(HandoverRow::expectedAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal allHanded = live.stream().map(HandoverRow::handedAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal outstanding = toHandIn.subtract(confirmedExpected).max(BigDecimal.ZERO);
            HandoverState status = live.stream().anyMatch(row -> "PENDING".equals(row.status()))
                    ? HandoverState.PENDING
                    : outstanding.signum() == 0 && !live.isEmpty() ? HandoverState.CONFIRMED
                            : HandoverState.NOT_COUNTED;
            BigDecimal still = stillByCurrency.getOrDefault(currency, BigDecimal.ZERO);
            tripCurrencies.add(new TripCurrency(currency, byMethod, paid, credit, toHandIn, still,
                    new Handover(status, allExpected, allHanded, outstanding)));
            totals.computeIfAbsent(currency, key -> new Totals())
                    .add(byMethod, paid, credit, toHandIn, confirmedHanded, outstanding, still);
        }
        return new TripCash(trip.id(), trip.shipmentNumber(), trip.status(), plan.trip().driverName(),
                tripCurrencies, stops);
    }

    private static BigDecimal net(List<CollectionRow> rows) {
        return rows.stream().map(CollectionRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static List<Payment> payments(List<CollectionRow> rows) {
        return rows.stream().map(row -> new Payment(row.method(), row.amount(), row.reference(), row.collectedAt()))
                .toList();
    }

    private static ByMethod byMethod(List<CollectionRow> rows) {
        return new ByMethod(sum(rows, CashPaymentMethod.CASH), sum(rows, CashPaymentMethod.TRANSFER),
                sum(rows, CashPaymentMethod.YAPE_PLIN), sum(rows, CashPaymentMethod.CHECK),
                sum(rows, CashPaymentMethod.CREDIT));
    }

    private static BigDecimal sum(List<CollectionRow> rows, CashPaymentMethod method) {
        return rows.stream().filter(row -> row.method() == method).map(CollectionRow::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** A running total of one currency over the day's trips. */
    private static final class Totals {
        private BigDecimal cash = BigDecimal.ZERO;
        private BigDecimal transfer = BigDecimal.ZERO;
        private BigDecimal wallet = BigDecimal.ZERO;
        private BigDecimal check = BigDecimal.ZERO;
        private BigDecimal creditMethod = BigDecimal.ZERO;
        private BigDecimal paid = BigDecimal.ZERO;
        private BigDecimal credit = BigDecimal.ZERO;
        private BigDecimal toHandIn = BigDecimal.ZERO;
        private BigDecimal handedIn = BigDecimal.ZERO;
        private BigDecimal pendingHandIn = BigDecimal.ZERO;
        private BigDecimal stillToCollect = BigDecimal.ZERO;

        void add(ByMethod byMethod, BigDecimal paidHere, BigDecimal creditHere, BigDecimal toHandInHere,
                BigDecimal handedInHere, BigDecimal pendingHere, BigDecimal stillHere) {
            cash = cash.add(byMethod.cash());
            transfer = transfer.add(byMethod.transfer());
            wallet = wallet.add(byMethod.yapePlin());
            check = check.add(byMethod.check());
            creditMethod = creditMethod.add(byMethod.credit());
            paid = paid.add(paidHere);
            credit = credit.add(creditHere);
            toHandIn = toHandIn.add(toHandInHere);
            handedIn = handedIn.add(handedInHere);
            pendingHandIn = pendingHandIn.add(pendingHere);
            stillToCollect = stillToCollect.add(stillHere);
        }

        CurrencyTotal toView(String currency) {
            return new CurrencyTotal(currency, new ByMethod(cash, transfer, wallet, check, creditMethod), paid, credit,
                    toHandIn, handedIn, pendingHandIn, stillToCollect);
        }
    }
}
