package com.ebim.tms.intelligence.application.hub;

import com.ebim.tms.fleet.application.FleetDocumentFilter;
import com.ebim.tms.fleet.application.FleetDocumentService;
import com.ebim.tms.fleet.application.FleetDocumentView;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskService;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskViews;
import com.ebim.tms.intelligence.domain.copilot.FindingSeverity;
import com.ebim.tms.intelligence.domain.delayrisk.RiskBand;
import com.ebim.tms.masterdata.application.LocationGeocodingAttentionService;
import com.ebim.tms.planning.application.TripMessageService;
import com.ebim.tms.settlement.application.CarrierInvoiceSummaryView;
import com.ebim.tms.settlement.application.SettlementService;
import com.ebim.tms.settlement.domain.InvoiceStatus;
import com.ebim.tms.shared.api.PageQuery;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.reference.FleetDocumentStatus;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Today's proactive insights for the AI hub (ADR-035 addendum "AI hub"): the few things worth a look
 * now, each with where to work it. Deterministic - read from the owning modules' application
 * services, ranked by rules - and free: no model call. The screen offers «Preguntar a la IA» on each,
 * which opens «Pregúntale al TMS» with a question composed from the insight's kind and reference.
 *
 * <p>Each family is read only under its own read permission, exactly as on its own screen; a family
 * the caller may not read is listed in {@code unavailable}, not silently empty.
 */
@Service
public class AiInsightsService {

    private static final Logger log = LoggerFactory.getLogger(AiInsightsService.class);

    static final int PER_KIND = 5;
    static final int DISCREPANCY_PAGE = 50;
    static final Duration MESSAGE_WAITING_LONG = Duration.ofMinutes(30);

    private final DelayRiskService delayRiskService;
    private final SettlementService settlementService;
    private final FleetDocumentService fleetDocumentService;
    private final LocationGeocodingAttentionService locationAttention;
    private final TripMessageService tripMessages;
    private final Clock clock;

    public AiInsightsService(DelayRiskService delayRiskService, SettlementService settlementService,
            FleetDocumentService fleetDocumentService, LocationGeocodingAttentionService locationAttention,
            TripMessageService tripMessages, Clock clock) {
        this.delayRiskService = delayRiskService;
        this.settlementService = settlementService;
        this.fleetDocumentService = fleetDocumentService;
        this.locationAttention = locationAttention;
        this.tripMessages = tripMessages;
        this.clock = clock;
    }

    /**
     * One thing to look at.
     *
     * @param kind DELAY_RISK, INVOICE_DISCREPANCY, FLEET_DOCUMENT_EXPIRED, FLEET_DOCUMENT_EXPIRING,
     *     ADDRESS_MISSING_COORDINATES, ADDRESS_IMPRECISE, DRIVER_MESSAGE_UNREAD
     * @param severity CRITICAL, HIGH, MEDIUM or LOW - decided here, by rule
     * @param reference what it is, as an operator names it: a shipment, invoice, vehicle or location code
     * @param metric the number that ranks it (probability %, days to expiry, unread messages), or null
     * @param link the screen where it is worked
     * @param args further placeholders for the sentence (never a person's name, phone or address)
     */
    @DeclaredNullability
    public record Insight(String kind, FindingSeverity severity, @Nullable String reference, @Nullable Long metric,
            @Nullable BigDecimal amount, @Nullable String currency, String link, Map<String, Object> args) {

        public Insight {
            args = args == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(args));
        }
    }

    /**
     * @param totals how many there are of each kind (the list shows the first few)
     * @param recoverable the open invoice differences above what was expected, per currency
     * @param unavailable the families the caller may not read
     */
    @DeclaredNullability
    public record InsightsView(LocalDate date, OffsetDateTime generatedAt, List<Insight> insights,
            Map<String, Long> totals, Map<String, BigDecimal> recoverable, List<String> unavailable) {

        public InsightsView {
            insights = List.copyOf(insights);
            totals = Map.copyOf(totals);
            recoverable = Map.copyOf(recoverable);
            unavailable = List.copyOf(unavailable);
        }
    }

    private static final List<FindingSeverity> SEVERITY_ORDER = List.of(FindingSeverity.CRITICAL, FindingSeverity.HIGH,
            FindingSeverity.MEDIUM, FindingSeverity.LOW);

    public InsightsView today(CompanyScope scope) {
        LocalDate today = scope.today();
        OffsetDateTime now = OffsetDateTime.now(clock);
        List<Insight> insights = new ArrayList<>();
        Map<String, Long> totals = new TreeMap<>();
        Map<String, BigDecimal> recoverable = new TreeMap<>();
        List<String> unavailable = new ArrayList<>();

        if (scope.has(Permission.MONITORING_TRANSPORT_READ)) {
            safely("delay risk", () -> delayRisks(delayRiskService.trips(scope, today), insights, totals));
        } else {
            unavailable.add("DELAY_RISK");
        }
        if (scope.has(Permission.SETTLEMENT_INVOICE_READ)) {
            safely("invoice discrepancies", () -> discrepancies(scope, insights, totals, recoverable));
        } else {
            unavailable.add("INVOICE_DISCREPANCY");
        }
        if (scope.has(Permission.FLEET_DOCUMENT_READ)) {
            safely("fleet documents", () -> fleetDocuments(scope, insights, totals));
        } else {
            unavailable.add("FLEET_DOCUMENTS");
        }
        if (scope.has(Permission.MASTERDATA_LOCATION_READ)) {
            safely("addresses", () -> addresses(scope, insights, totals));
        } else {
            unavailable.add("ADDRESSES");
        }
        if (scope.has(Permission.PLANNING_TRIP_READ) && !scope.isCarrierScoped()) {
            safely("driver messages", () -> driverMessages(scope, now, insights, totals));
        } else {
            unavailable.add("DRIVER_MESSAGES");
        }

        insights.sort(Comparator.comparingInt((Insight insight) -> SEVERITY_ORDER.indexOf(insight.severity()))
                .thenComparing(insight -> insight.metric() == null ? 0 : -insight.metric()));
        return new InsightsView(today, now, insights, totals, recoverable, unavailable);
    }

    static void delayRisks(DelayRiskViews.TripsView view, List<Insight> insights, Map<String, Long> totals) {
        List<DelayRiskViews.TripRisk> risky = view.trips().stream()
                .filter(trip -> trip.band() == RiskBand.HIGH || trip.band() == RiskBand.MEDIUM)
                .filter(trip -> trip.probability() != null)
                .sorted(Comparator.comparing(DelayRiskViews.TripRisk::probability).reversed())
                .toList();
        totals.put("DELAY_RISK", (long) risky.size());
        totals.put("DELAY_RISK_HIGH", risky.stream().filter(trip -> trip.band() == RiskBand.HIGH).count());
        for (DelayRiskViews.TripRisk trip : risky.stream().limit(PER_KIND).toList()) {
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("band", trip.band().name());
            args.put("status", trip.tripStatus());
            args.put("stop", trip.worstStopSequence());
            args.put("destination", trip.worstStopName());
            args.put("expectedDelayMinutes", trip.expectedDelayMinutes());
            args.put("provenance", trip.provenance() == null ? null : trip.provenance().name());
            FindingSeverity severity = trip.band() == RiskBand.HIGH ? FindingSeverity.HIGH : FindingSeverity.MEDIUM;
            insights.add(new Insight("DELAY_RISK", severity, trip.shipmentNumber(),
                    Math.round(trip.probability() * 100), null, null, tripLink(trip.tripId()), args));
        }
    }

    private void discrepancies(CompanyScope scope, List<Insight> insights, Map<String, Long> totals,
            Map<String, BigDecimal> recoverable) {
        PageResponse<CarrierInvoiceSummaryView> page = settlementService.list(scope, null,
                List.of(InvoiceStatus.DISCREPANCY, InvoiceStatus.UNDER_REVIEW), new PageQuery(0, DISCREPANCY_PAGE, null));
        totals.put("INVOICE_DISCREPANCY", page.totalElements());
        List<CarrierInvoiceSummaryView> open = new ArrayList<>(page.content());
        for (CarrierInvoiceSummaryView invoice : open) {
            if (invoice.differenceAmount() != null && invoice.differenceAmount().signum() > 0 && invoice.currency() != null) {
                recoverable.merge(invoice.currency().strip(), invoice.differenceAmount(), BigDecimal::add);
            }
        }
        open.sort(Comparator.comparing((CarrierInvoiceSummaryView invoice) -> invoice.differenceAmount() == null
                ? BigDecimal.ZERO : invoice.differenceAmount().abs()).reversed());
        for (CarrierInvoiceSummaryView invoice : open.stream().limit(PER_KIND).toList()) {
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("carrier", invoice.carrierName());
            args.put("billed", invoice.totalAmount());
            args.put("expected", invoice.expectedAmount());
            args.put("status", invoice.status() == null ? null : invoice.status().name());
            boolean over = invoice.differenceAmount() != null && invoice.differenceAmount().signum() > 0;
            FindingSeverity severity = over ? FindingSeverity.HIGH : FindingSeverity.MEDIUM;
            insights.add(new Insight("INVOICE_DISCREPANCY", severity, invoice.invoiceNumber(), null,
                    invoice.differenceAmount(), invoice.currency(), "/settlement?invoice=" + invoice.id(), args));
        }
    }

    private void fleetDocuments(CompanyScope scope, List<Insight> insights, Map<String, Long> totals) {
        for (FleetDocumentStatus status : List.of(FleetDocumentStatus.EXPIRED, FleetDocumentStatus.EXPIRING_SOON)) {
            PageResponse<FleetDocumentView> page = fleetDocumentService.list(scope,
                    new FleetDocumentFilter(null, null, null, null, status, true), new PageQuery(0, PER_KIND, null));
            String kind = status == FleetDocumentStatus.EXPIRED ? "FLEET_DOCUMENT_EXPIRED" : "FLEET_DOCUMENT_EXPIRING";
            totals.put(kind, page.totalElements());
            for (FleetDocumentView document : page.content()) {
                Map<String, Object> args = new LinkedHashMap<>();
                args.put("subjectType", document.subjectType() == null ? null : document.subjectType().name());
                args.put("documentType", document.documentType() == null ? null : document.documentType().name());
                args.put("mandatory", document.mandatory());
                args.put("expiresOn", document.expiresOn() == null ? null : document.expiresOn().toString());
                FindingSeverity severity = status == FleetDocumentStatus.EXPIRED
                        ? (document.mandatory() ? FindingSeverity.HIGH : FindingSeverity.MEDIUM) : FindingSeverity.LOW;
                insights.add(new Insight(kind, severity, document.subjectCode(), document.daysToExpiry(), null, null,
                        "/fleet/documents", args));
            }
        }
    }

    private void addresses(CompanyScope scope, List<Insight> insights, Map<String, Long> totals) {
        LocationGeocodingAttentionService.GeocodingAttentionView view = locationAttention.attention(scope, PER_KIND);
        totals.put("ADDRESS_MISSING_COORDINATES", view.missingCoordinates());
        totals.put("ADDRESS_IMPRECISE", view.imprecise());
        for (LocationGeocodingAttentionService.Item item : view.items()) {
            boolean missing = "MISSING_COORDINATES".equals(item.issue());
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("name", item.name());
            args.put("precision", item.precision() == null ? null : item.precision().name());
            insights.add(new Insight(missing ? "ADDRESS_MISSING_COORDINATES" : "ADDRESS_IMPRECISE",
                    missing ? FindingSeverity.MEDIUM : FindingSeverity.LOW, item.code(), null, null, null,
                    "/masters/locations?search=" + item.code(), args));
        }
    }

    private void driverMessages(CompanyScope scope, OffsetDateTime now, List<Insight> insights,
            Map<String, Long> totals) {
        List<TripMessageService.UnreadTripView> unread = tripMessages.officeUnread(scope);
        totals.put("DRIVER_MESSAGE_UNREAD", (long) unread.size());
        unread.stream()
                .sorted(Comparator.comparing(TripMessageService.UnreadTripView::lastMessageAt,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .limit(PER_KIND)
                .forEach(trip -> {
                    boolean waitingLong = trip.lastMessageAt() != null
                            && Duration.between(trip.lastMessageAt(), now).compareTo(MESSAGE_WAITING_LONG) > 0;
                    Map<String, Object> args = new LinkedHashMap<>();
                    args.put("lastMessageAt", trip.lastMessageAt() == null ? null : trip.lastMessageAt().toString());
                    FindingSeverity severity = waitingLong ? FindingSeverity.HIGH : FindingSeverity.MEDIUM;
                    insights.add(new Insight("DRIVER_MESSAGE_UNREAD", severity, trip.shipmentNumber(),
                            (long) trip.unreadCount(), null, null, tripLink(trip.tripId()), args));
                });
    }

    private static void safely(String family, Runnable read) {
        try {
            read.run();
        } catch (RuntimeException failed) {
            // A family that fails to load is skipped, not fatal - as in the copilot (ADR-035).
            log.warn("AI hub insights could not read {}: {}", family, failed.getClass().getSimpleName());
        }
    }

    /** The trip workspace, where a trip's insight is worked. */
    static String tripLink(UUID tripId) {
        return "/trips/" + tripId;
    }
}
