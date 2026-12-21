package com.ebim.tms.intelligence.application.documents;

import com.ebim.tms.fleet.application.CarrierFilter;
import com.ebim.tms.fleet.application.CarrierService;
import com.ebim.tms.fleet.application.CarrierView;
import com.ebim.tms.orders.application.OrderDocumentQueryService;
import com.ebim.tms.planning.application.DocumentDeliveryMonitorService;
import com.ebim.tms.planning.application.DocumentDeliveryRowView;
import com.ebim.tms.planning.application.TripDocumentQueryService;
import com.ebim.tms.planning.application.TripFilter;
import com.ebim.tms.planning.application.TripService;
import com.ebim.tms.planning.application.TripView;
import com.ebim.tms.settlement.application.FiscalSettingsService;
import com.ebim.tms.settlement.application.TaxRegimeView;
import com.ebim.tms.shared.api.PageQuery;
import com.ebim.tms.shared.reference.LogisticsDocumentPort;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

/**
 * Collects the TMS side of IA-2's comparisons through the owning modules' application services, so
 * their tenant predicates and RLS apply exactly as on their own screens (ADR-035 §5). Each family is
 * read only when the caller holds its read permission; a context id the caller names explicitly
 * ({@code tripId}, {@code orderId}, {@code documentDeliveryId}, {@code carrierId}) is refused with 403
 * without that permission and answers 404 when it is not the caller's company's - <b>before</b> any
 * model token is spent.
 *
 * <p>Nothing collected here is sent to the model.
 */
@Component
public class DocumentFactCollector {

    /** Invoice lines rarely name more shipments than this; more are not looked up. */
    static final int MAX_SHIPMENT_LOOKUPS = 20;

    private final FiscalSettingsService fiscalSettings;
    private final CarrierService carriers;
    private final TripService trips;
    private final TripDocumentQueryService tripDocuments;
    private final OrderDocumentQueryService orderDocuments;
    private final DocumentDeliveryMonitorService deliveries;
    private final Clock clock;

    public DocumentFactCollector(FiscalSettingsService fiscalSettings, CarrierService carriers, TripService trips,
            TripDocumentQueryService tripDocuments, OrderDocumentQueryService orderDocuments,
            DocumentDeliveryMonitorService deliveries, Clock clock) {
        this.fiscalSettings = fiscalSettings;
        this.carriers = carriers;
        this.trips = trips;
        this.tripDocuments = tripDocuments;
        this.orderDocuments = orderDocuments;
        this.deliveries = deliveries;
        this.clock = clock;
    }

    /** What the request's context ids point at. Throws 403/404 for an id the caller may not use. */
    public DocumentFacts collect(CompanyScope scope, ReadableDocumentType type, DocumentContext context) {
        DocumentFacts facts = DocumentFacts.empty(LocalDate.now(clock.withZone(scope.zoneId())), scope.zoneId());

        if (type == ReadableDocumentType.INVOICE && scope.has(Permission.SETTLEMENT_INVOICE_READ)) {
            facts = facts.withRegime(regime(fiscalSettings.get(scope)));
        }
        if (context.carrierId() != null) {
            require(scope, Permission.FLEET_CARRIER_READ);
            facts = facts.withSelectedCarrier(carrier(carriers.get(scope, context.carrierId())));
        }

        UUID tripId = context.tripId();
        if (context.documentDeliveryId() != null) {
            require(scope, Permission.PLANNING_DOCUMENT_DELIVERY_READ);
            DocumentDeliveryRowView row = deliveries.detail(scope, context.documentDeliveryId()).delivery();
            facts = facts.withDelivery(new DocumentFacts.Delivery(row.id(), row.tripId(),
                    row.documentType().name(), row.documentNumber(), row.dispatchedAt(), row.reportedAt(),
                    row.status() == null ? null : row.status().name()));
        }
        if (tripId != null) {
            require(scope, Permission.PLANNING_TRIP_READ);
            facts = facts.withTrip(trip(scope, trips.get(scope, tripId).trip()));
            if (type == ReadableDocumentType.REMISSION_GUIDE && scope.has(Permission.ORDERS_ORDER_READ)) {
                List<DocumentFacts.RegisteredDocument> registered = new ArrayList<>();
                tripDocuments.documentsOf(scope, tripId)
                        .forEach(entry -> entry.documents().forEach(document -> registered.add(registered(document))));
                facts = facts.withRegisteredDocuments(registered);
            }
        }
        if (context.orderId() != null) {
            require(scope, Permission.ORDERS_ORDER_READ);
            List<DocumentFacts.RegisteredDocument> registered = new ArrayList<>(
                    facts.registeredDocuments() == null ? List.of() : facts.registeredDocuments());
            Set<UUID> seen = new LinkedHashSet<>(registered.stream().map(DocumentFacts.RegisteredDocument::id).toList());
            for (LogisticsDocumentPort.Document document : orderDocuments.documentsOf(scope, context.orderId())) {
                if (seen.add(document.id())) {
                    registered.add(registered(document));
                }
            }
            facts = facts.withRegisteredDocuments(registered);
        }
        return facts;
    }

    /** The lookups that depend on what was read: the carrier with the issuer's RUC, the lines' shipments. */
    public DocumentFacts enrich(CompanyScope scope, DocumentFacts facts, ExtractedDocument document) {
        if (document.type() != ReadableDocumentType.INVOICE) {
            return facts;
        }
        String issuer = document.text("issuerTaxId");
        if (issuer != null && scope.has(Permission.FLEET_CARRIER_READ)) {
            List<DocumentFacts.Carrier> matching = carriers.list(scope, new CarrierFilter(null, null, issuer, null),
                            new PageQuery(0, 10, null))
                    .content().stream()
                    .filter(view -> view.taxIdValue() != null && view.taxIdValue().replaceAll("\\D", "").equals(issuer))
                    .sorted((left, right) -> Boolean.compare(right.active(), left.active()))
                    .map(DocumentFactCollector::carrier)
                    .toList();
            facts = facts.withIssuerCarriers(matching);
        }
        if (scope.has(Permission.PLANNING_TRIP_READ)) {
            Map<String, DocumentFacts.Trip> byShipment = new LinkedHashMap<>();
            for (ExtractedDocument.Line line : document.lines()) {
                String reference = line.shipmentReference();
                if (reference == null || byShipment.size() >= MAX_SHIPMENT_LOOKUPS) {
                    continue;
                }
                String key = DocumentCrossChecks.shipmentKey(reference);
                if (byShipment.containsKey(key)) {
                    continue;
                }
                trips.list(scope, new TripFilter(reference, null, null, null, null, null, null, null),
                                new PageQuery(0, 5, null))
                        .content().stream()
                        .filter(view -> DocumentCrossChecks.shipmentKey(view.shipmentNumber()).equals(key))
                        .findFirst()
                        .ifPresent(view -> byShipment.put(key, trip(scope, view)));
            }
            facts = facts.withTripsByShipment(byShipment);
        }
        return facts;
    }

    private DocumentFacts.Trip trip(CompanyScope scope, TripView view) {
        String carrierTaxId = null;
        if (view.carrierId() != null && scope.has(Permission.FLEET_CARRIER_READ)) {
            carrierTaxId = carriers.get(scope, view.carrierId()).taxIdValue();
        }
        return new DocumentFacts.Trip(view.id(), view.shipmentNumber(), view.vehicleLicensePlate(), view.carrierId(),
                view.carrierName(), carrierTaxId);
    }

    private static DocumentFacts.Carrier carrier(CarrierView view) {
        return new DocumentFacts.Carrier(view.id(), view.businessName(), view.taxIdType(), view.taxIdValue());
    }

    private static DocumentFacts.Regime regime(TaxRegimeView view) {
        return new DocumentFacts.Regime(view.country(), view.vatLabel(),
                view.taxId() == null ? null : view.taxId().rule().name(),
                view.documentNumber() == null ? null : view.documentNumber().pattern(),
                view.documentNumber() == null ? null : view.documentNumber().placeholder(),
                view.allowedVatRates(), view.breakdownTolerance());
    }

    private static DocumentFacts.RegisteredDocument registered(LogisticsDocumentPort.Document document) {
        LogisticsDocumentPort.Fiscal fiscal = document.fiscal() == null ? LogisticsDocumentPort.Fiscal.NONE
                : document.fiscal();
        return new DocumentFacts.RegisteredDocument(document.id(), document.documentType().name(),
                document.documentNumber(), document.issueDate(), document.issuerTaxId(), fiscal.fiscalCountry(),
                fiscal.authorizationNumber(), fiscal.transportStartDate(), fiscal.carrierTaxId(),
                fiscal.vehiclePlate());
    }

    private static void require(CompanyScope scope, Permission permission) {
        if (!scope.has(permission)) {
            throw new AccessDeniedException("Reading this context requires " + permission.code() + ".");
        }
    }
}
