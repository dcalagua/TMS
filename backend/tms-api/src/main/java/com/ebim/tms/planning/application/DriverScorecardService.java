package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.DriverScorecardCalculator.CodFacts;
import com.ebim.tms.planning.application.DriverScorecardCalculator.DriverIdentity;
import com.ebim.tms.planning.application.DriverScorecardCalculator.TripFacts;
import com.ebim.tms.planning.application.DriverScorecardView.CarrierRollup;
import com.ebim.tms.planning.application.DriverScorecardView.DriverRow;
import com.ebim.tms.planning.application.DriverScorecardView.FailureReasonCount;
import com.ebim.tms.planning.application.port.CodCollectionStorePort;
import com.ebim.tms.planning.application.port.DriverScorecardQueriesPort;
import com.ebim.tms.planning.application.port.DriverScorecardQueriesPort.DeliveryTotals;
import com.ebim.tms.planning.application.port.DriverScorecardQueriesPort.HandedOverOrder;
import com.ebim.tms.planning.application.port.DriverScorecardQueriesPort.LoadCheck;
import com.ebim.tms.planning.application.port.DriverScorecardQueriesPort.ScopedTrip;
import com.ebim.tms.planning.application.port.DriverScorecardQueriesPort.StopTotals;
import com.ebim.tms.planning.domain.TripExceptionType;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.reference.CarrierLookupPort;
import com.ebim.tms.shared.reference.DeliverySurveyLookupPort;
import com.ebim.tms.shared.reference.DriverLookupPort;
import com.ebim.tms.shared.reference.DriverReference;
import com.ebim.tms.shared.reference.LatestPositionPort;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The driver scorecard (ADR-041 section 2): the carrier scorecard's discipline, per driver.
 *
 * <p>Read-only. Six grouped statements over planning's tables ({@link DriverScorecardQueriesPort}), the
 * ratings through {@link DeliverySurveyLookupPort}, the driven kilometres through
 * {@link LatestPositionPort} and - only for a caller with {@code settlement.invoice:read} - the cash on
 * delivery through {@link CodCollectionStorePort#tripRows}. The arithmetic is {@link DriverScorecardCalculator}'s.
 *
 * <p>Kilometres: planned is what the sequence optimiser left on the trip ({@code trip.sequence_result_km},
 * V78); driven is what the retained positions draw. A trip counts only when it has both, so the two
 * totals always describe the same trips. Positions are kept for a limited time (tracking retention), so
 * an old range has fewer measured trips - said by {@code kmTripsMeasured}, never hidden.
 */
@Service
public class DriverScorecardService {

    public static final int TRIP_LIMIT = 500;

    private final DriverScorecardQueriesPort queries;
    private final CodCollectionStorePort cod;
    private final DriverLookupPort drivers;
    private final CarrierLookupPort carriers;
    private final DeliverySurveyLookupPort surveys;
    private final LatestPositionPort positions;
    private final Clock clock;

    public DriverScorecardService(DriverScorecardQueriesPort queries, CodCollectionStorePort cod,
            DriverLookupPort drivers, CarrierLookupPort carriers, DeliverySurveyLookupPort surveys,
            LatestPositionPort positions, Clock clock) {
        this.queries = queries;
        this.cod = cod;
        this.drivers = drivers;
        this.carriers = carriers;
        this.surveys = surveys;
        this.positions = positions;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public DriverScorecardView report(CompanyScope scope, KpiFilter filter, UUID carrierId) {
        KpiRange range = KpiRange.of(scope, filter);
        UUID companyId = scope.companyId();
        List<ScopedTrip> trips = queries.trips(companyId, range.from(), range.to(), null);
        Map<UUID, DriverReference> references = drivers.findAllInCompany(
                trips.stream().map(ScopedTrip::driverId).collect(Collectors.toSet()), companyId);
        if (carrierId != null) {
            // The driver's carrier, as the fleet master says; a trip of another carrier's truck driven by
            // this carrier's driver is still this driver's.
            trips = trips.stream().filter(trip -> {
                DriverReference driver = references.get(trip.driverId());
                return carrierId.equals(driver != null ? driver.carrierId() : trip.carrierId());
            }).toList();
        }
        List<TripFacts> facts = facts(scope, range, trips, null);

        Map<UUID, List<FailureReasonCount>> reasons = queries.failureReasons(companyId, range.from(), range.to(), null)
                .stream().collect(Collectors.groupingBy(DriverScorecardQueriesPort.FailureReason::driverId,
                        Collectors.mapping(reason -> new FailureReasonCount(TripExceptionType.valueOf(reason.reason()),
                                reason.count()),
                                Collectors.toList())));
        boolean codVisible = scope.has(Permission.SETTLEMENT_INVOICE_READ);
        List<CodFacts> codFacts = codVisible ? codFacts(companyId, range) : null;

        Map<UUID, DriverIdentity> identities = new HashMap<>();
        references.forEach((id, driver) -> identities.put(id,
                new DriverIdentity(driver.code(), driver.fullName(), driver.carrierId())));
        Set<UUID> carrierIds = new HashSet<>();
        references.values().stream().map(DriverReference::carrierId).filter(Objects::nonNull).forEach(carrierIds::add);
        trips.stream().map(ScopedTrip::carrierId).filter(Objects::nonNull).forEach(carrierIds::add);
        Map<UUID, String> carrierNames = new HashMap<>();
        if (!carrierIds.isEmpty()) {
            carriers.findAllInCompany(carrierIds, companyId).forEach((id, carrier) -> carrierNames.put(id, carrier.name()));
        }

        List<DriverRow> rows = DriverScorecardCalculator.drivers(facts, identities, carrierNames, reasons, codFacts);
        List<CarrierRollup> rollups = DriverScorecardCalculator.carriers(rows);
        return new DriverScorecardView(range.from(), range.to(), range.days(), OffsetDateTime.now(clock), codVisible,
                rows, rollups);
    }

    /** One driver's trips in the range, newest first, capped and saying so. */
    @Transactional(readOnly = true)
    public DriverScorecardView.TripsView trips(CompanyScope scope, KpiFilter filter, UUID driverId) {
        if (driverId == null) {
            throw new InvalidRequestException("driverId is required.");
        }
        KpiRange range = KpiRange.of(scope, filter);
        List<ScopedTrip> all = queries.trips(scope.companyId(), range.from(), range.to(), driverId);
        boolean truncated = all.size() > TRIP_LIMIT;
        List<ScopedTrip> trips = truncated ? all.subList(0, TRIP_LIMIT) : all;
        List<TripFacts> facts = facts(scope, range, trips, driverId);
        Map<UUID, TripFacts> byTrip = facts.stream().collect(Collectors.toMap(TripFacts::tripId, Function.identity()));
        DriverReference driver = drivers.findAllInCompany(Set.of(driverId), scope.companyId()).get(driverId);
        List<DriverScorecardView.TripRow> rows = new ArrayList<>();
        for (ScopedTrip trip : trips) {
            TripFacts fact = byTrip.get(trip.tripId());
            rows.add(new DriverScorecardView.TripRow(trip.tripId(), trip.shipmentNumber(), trip.planningDate(),
                    TripStatus.valueOf(trip.status()), fact.stops(), fact.arrivalsMeasured(), fact.arrivalsOnTime(),
                    fact.delivered(), fact.partial(), fact.failed(), fact.handovers(), fact.complete(),
                    fact.plannedKm(), fact.drivenKm(), DriverScorecardCalculator.average(fact.ratings()),
                    Boolean.TRUE.equals(fact.loadCheck())));
        }
        return new DriverScorecardView.TripsView(driverId, driver == null ? null : driver.fullName(), range.from(),
                range.to(), truncated, rows);
    }

    /** Every per-trip statement once for the range, joined in memory by trip. */
    private List<TripFacts> facts(CompanyScope scope, KpiRange range, List<ScopedTrip> trips, UUID driverId) {
        if (trips.isEmpty()) {
            return List.of();
        }
        UUID companyId = scope.companyId();
        Map<UUID, StopTotals> stops = queries.stopTotals(companyId, range.from(), range.to(), driverId,
                scope.zoneId().getId()).stream().collect(Collectors.toMap(StopTotals::tripId, Function.identity()));
        Map<UUID, DeliveryTotals> deliveries = queries.deliveryTotals(companyId, range.from(), range.to(), driverId)
                .stream().collect(Collectors.toMap(DeliveryTotals::tripId, Function.identity()));
        Map<UUID, LoadCheck> loadChecks = queries.loadChecks(companyId, range.from(), range.to(), driverId).stream()
                .collect(Collectors.toMap(LoadCheck::tripId, Function.identity(), (left, right) -> left));
        List<HandedOverOrder> handedOver = queries.handedOverOrders(companyId, range.from(), range.to(), driverId);
        Map<UUID, Integer> ratings = surveys.ratingsOf(
                handedOver.stream().map(HandedOverOrder::orderId).collect(Collectors.toSet()), companyId);
        Map<UUID, List<Integer>> ratingsByTrip = new HashMap<>();
        handedOver.forEach(order -> {
            Integer rating = ratings.get(order.orderId());
            if (rating != null) {
                ratingsByTrip.computeIfAbsent(order.tripId(), key -> new ArrayList<>()).add(rating);
            }
        });
        Map<UUID, BigDecimal> driven = positions.drivenKmByTrip(companyId,
                trips.stream().filter(trip -> trip.plannedKm() != null).map(ScopedTrip::tripId).toList());

        List<TripFacts> facts = new ArrayList<>(trips.size());
        for (ScopedTrip trip : trips) {
            StopTotals stop = stops.get(trip.tripId());
            DeliveryTotals delivery = deliveries.get(trip.tripId());
            LoadCheck check = loadChecks.get(trip.tripId());
            facts.add(new TripFacts(trip.tripId(), trip.driverId(), trip.carrierId(),
                    stop == null ? 0 : stop.stops(), stop == null ? 0 : stop.measured(),
                    stop == null ? 0 : stop.onTime(), stop == null ? 0 : stop.inWindow(),
                    delivery == null ? 0 : delivery.deliveries(), delivery == null ? 0 : delivery.delivered(),
                    delivery == null ? 0 : delivery.partial(), delivery == null ? 0 : delivery.failed(),
                    delivery == null ? 0 : delivery.notAttempted(), delivery == null ? 0 : delivery.handovers(),
                    delivery == null ? 0 : delivery.withPhoto(), delivery == null ? 0 : delivery.withSignature(),
                    delivery == null ? 0 : delivery.complete(), check == null ? null : check.withDiscrepancies(),
                    check == null ? 0 : check.lines(), ratingsByTrip.getOrDefault(trip.tripId(), List.of()),
                    trip.plannedKm(), driven.get(trip.tripId())));
        }
        return facts;
    }

    /** Cash on delivery per driver and currency, from the «Cobranza en ruta» rows of the range. */
    private List<CodFacts> codFacts(UUID companyId, KpiRange range) {
        Map<String, CodFacts> byKey = new HashMap<>();
        for (CodCollectionStorePort.TripRow row
                : cod.tripRows(companyId, range.from(), range.to(), null, null, false)) {
            if (row.driverId() == null) {
                continue;
            }
            String key = row.driverId() + "|" + row.currency();
            BigDecimal covered = row.paid().add(row.credit());
            byKey.merge(key, new CodFacts(row.driverId(), row.currency(), row.ordersDue(), row.due(), covered),
                    (left, right) -> new CodFacts(left.driverId(), left.currency(), left.orders() + right.orders(),
                            left.due().add(right.due()), left.covered().add(right.covered())));
        }
        return new ArrayList<>(byKey.values());
    }
}
