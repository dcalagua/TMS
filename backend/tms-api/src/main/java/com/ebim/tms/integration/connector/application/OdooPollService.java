package com.ebim.tms.integration.connector.application;

import com.ebim.tms.integration.application.WebhookSecretVault;
import com.ebim.tms.integration.connector.domain.ConnectorEventStatus;
import com.ebim.tms.integration.connector.domain.OrderConnector;
import com.ebim.tms.integration.connector.domain.OrderConnectorEvent;
import com.ebim.tms.integration.connector.infrastructure.OrderConnectorDirectory;
import com.ebim.tms.integration.connector.infrastructure.OrderConnectorEventRepository;
import com.ebim.tms.integration.connector.infrastructure.OrderConnectorRepository;
import com.ebim.tms.shared.reference.OrderFulfillmentPort;
import com.ebim.tms.shared.reference.OrderFulfillmentStatus;
import com.ebim.tms.shared.reference.TrackingLinkIssuerPort;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.SystemJobAuthentication;
import com.ebim.tms.shared.security.TenantSuspendedException;
import com.ebim.tms.shared.security.CommercialAccessSuspendedException;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.util.HtmlUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Pulls outgoing deliveries from Odoo for the Odoo connectors (ADR-038).
 *
 * <h2>Shape</h2>
 *
 * <ol>
 *   <li><b>Claim</b> - one cross-tenant statement leases the due connectors {@code FOR UPDATE SKIP LOCKED}
 *       ({@link OrderConnectorDirectory#claimDuePolls}); two instances never poll the same Odoo.</li>
 *   <li><b>Per connector, in its company</b> - suspension and commercial access first (ADR-021, ADR-017:
 *       a suspended tenant is not polled, its cursor does not move, nothing is lost); then
 *       {@code common.authenticate} and {@code stock.picking.search_read} of outgoing deliveries in the
 *       mapped states, incremental by {@code write_date} from the stored cursor ({@code >=}: equal
 *       timestamps are re-read and recognised as duplicates by the event key, so none is skipped at a page
 *       boundary).</li>
 *   <li><b>Each delivery</b> - partner, moves and products read in three batched calls; the four answers
 *       are stored as the event payload, mapped ({@link OdooPickingMapper}) and applied by
 *       {@link OrderConnectorIntakeService}, as the connector's credential.</li>
 *   <li><b>Write-back</b> (opt-in per connector) - a chatter note on the delivery when TMS registered the
 *       order (with the customer tracking link) and when it was delivered. A note only: TMS writes no
 *       field of an Odoo record.</li>
 * </ol>
 *
 * <p>The schedule itself is {@code OdooPollScheduler}, off unless
 * {@code tms.connectors.odoo.polling.enabled=true}; "Sincronizar ahora" runs {@link #pollNow} for one
 * connector on a person's request, with the same rules.
 */
@Service
public class OdooPollService {

    private static final Logger log = LoggerFactory.getLogger(OdooPollService.class);

    static final String PICKING = "stock.picking";
    static final List<String> PICKING_FIELDS = List.of("id", "name", "state", "origin", "scheduled_date",
            "date_deadline", "create_date", "write_date", "partner_id", "note");
    static final List<String> PARTNER_FIELDS = List.of("id", "name", "commercial_company_name", "street", "street2",
            "city", "state_id", "zip", "country_code", "phone", "mobile", "email", "partner_latitude",
            "partner_longitude");
    static final List<String> MOVE_FIELDS = List.of("id", "picking_id", "product_id", "product_uom_qty", "product_uom",
            "name");
    static final List<String> PRODUCT_FIELDS = List.of("id", "default_code", "name", "weight", "volume");

    private static final int WRITE_BACK_BATCH = 20;
    private static final int MAX_ERROR = 1000;

    private final OrderConnectorDirectory directory;
    private final OrderConnectorRuntime runtime;
    private final OrderConnectorIntakeService intake;
    private final OrderConnectorRepository connectors;
    private final OrderConnectorEventRepository events;
    private final OdooGateway odoo;
    private final WebhookSecretVault vault;
    private final TrackingLinkIssuerPort trackingLinks;
    private final OrderFulfillmentPort fulfillment;
    private final ObjectMapper json;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final Duration interval;
    private final Duration lease;
    private final int claimSize;
    private final int pageSize;
    private final String publicBaseUrl;

    public OdooPollService(OrderConnectorDirectory directory, OrderConnectorRuntime runtime,
            OrderConnectorIntakeService intake, OrderConnectorRepository connectors,
            OrderConnectorEventRepository events, OdooGateway odoo, WebhookSecretVault vault,
            TrackingLinkIssuerPort trackingLinks, OrderFulfillmentPort fulfillment, ObjectMapper json,
            PlatformTransactionManager transactionManager, Clock clock,
            @Value("${tms.connectors.odoo.poll-interval:5m}") Duration interval,
            @Value("${tms.connectors.odoo.lease:10m}") Duration lease,
            @Value("${tms.connectors.odoo.claim-size:10}") int claimSize,
            @Value("${tms.connectors.odoo.page-size:50}") int pageSize,
            @Value("${tms.customer-notifications.public-base-url:http://localhost:5173}") String publicBaseUrl) {
        this.directory = directory;
        this.runtime = runtime;
        this.intake = intake;
        this.connectors = connectors;
        this.events = events;
        this.odoo = odoo;
        this.vault = vault;
        this.trackingLinks = trackingLinks;
        this.fulfillment = fulfillment;
        this.json = json;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.interval = interval;
        this.lease = lease;
        this.claimSize = Math.max(1, claimSize);
        this.pageSize = Math.max(1, Math.min(pageSize, 500));
        this.publicBaseUrl = publicBaseUrl == null ? "" : publicBaseUrl.replaceAll("/+$", "");
    }

    /** What one poll of one connector did. */
    public record PollResult(int read, int created, int updated, int held, int skipped, int failed, int duplicates,
            int writtenBack, String cursor, String error) {

        static PollResult failed(String error) {
            return new PollResult(0, 0, 0, 0, 0, 0, 0, 0, null, error);
        }
    }

    /** The scheduler's pass: every due connector of every company, each in its own company. */
    public int pollDue() {
        int polled = 0;
        for (OrderConnectorDirectory.DuePoll due : directory.claimDuePolls(claimSize, lease)) {
            try {
                Optional<OrderConnectorRuntime.Bound> bound = runtime.bind(due.id(), due.companyId());
                if (bound.isEmpty()) {
                    continue; // inactive company or revoked credential: stays leased, re-examined later
                }
                pollBound(bound.get());
                polled++;
            } catch (RuntimeException failure) {
                log.error("Odoo poll of connector {} failed; the next pass retries", due.id(), failure);
            }
        }
        return polled;
    }

    /** "Sincronizar ahora": one connector, on a person's request, by the same rules as the schedule. */
    public PollResult pollNow(OrderConnectorRuntime.Bound bound) {
        return pollBound(bound);
    }

    private PollResult pollBound(OrderConnectorRuntime.Bound bound) {
        CompanyScope scope = bound.scope();
        OrderConnector connector = bound.connector();
        try {
            runtime.requireOperational(scope);
        } catch (TenantSuspendedException | CommercialAccessSuspendedException suspended) {
            // Not polled, cursor untouched: what Odoo has will still be there when the tenant is lifted.
            recordPoll(scope, connector, null, "Empresa suspendida: no se sincroniza mientras dure la suspensión.");
            return PollResult.failed("TENANT_SUSPENDED");
        }
        return runtime.runAs(bound, () -> {
            try {
                PollResult result = poll(bound);
                recordPoll(scope, connector, result.cursor(), null);
                return result;
            } catch (OdooGateway.OdooException unreachable) {
                recordPoll(scope, connector, null, unreachable.getMessage());
                return PollResult.failed(unreachable.getMessage());
            }
        });
    }

    private PollResult poll(OrderConnectorRuntime.Bound bound) {
        OrderConnector connector = bound.connector();
        CompanyScope scope = bound.scope();
        OdooGateway.Session session = odoo.authenticate(connector.odooBaseUrl(), connector.odooDatabase(),
                connector.odooUsername(), vault.open(connector.secretCiphertext()));

        Set<String> states = new LinkedHashSet<>(connector.acceptStatusSet());
        states.addAll(connector.cancelStatusSet());
        List<Object> domain = new ArrayList<>();
        domain.add(List.of("picking_type_code", "=", "outgoing"));
        if (!states.isEmpty()) {
            domain.add(List.of("state", "in", List.copyOf(states)));
        }
        if (connector.pollCursor() != null) {
            domain.add(List.of("write_date", ">=", connector.pollCursor()));
        }
        List<JsonNode> pickings = odoo.searchRead(session, PICKING, domain, PICKING_FIELDS, "write_date asc, id asc",
                pageSize);

        Map<Integer, JsonNode> partners = byId(odoo.read(session, "res.partner",
                ids(pickings, "partner_id"), PARTNER_FIELDS));
        List<Integer> pickingIds = pickings.stream().map(p -> p.get("id").asInt()).toList();
        List<JsonNode> moves = pickingIds.isEmpty() ? List.of()
                : odoo.searchRead(session, "stock.move", List.of(List.of("picking_id", "in", pickingIds)), MOVE_FIELDS,
                        "id asc", null);
        Map<Integer, JsonNode> products = byId(odoo.read(session, "product.product", ids(moves, "product_id"),
                PRODUCT_FIELDS));

        int created = 0;
        int updated = 0;
        int held = 0;
        int skipped = 0;
        int failed = 0;
        int duplicates = 0;
        String cursor = connector.pollCursor();
        for (JsonNode picking : pickings) {
            ObjectNode document = document(picking, partners, moves, products);
            String payload = json.writeValueAsString(document);
            String writeDate = ConnectorJson.text(picking, "write_date");
            try {
                ConnectorOrder order = OdooPickingMapper.map(document, scope.zoneId());
                Optional<OrderConnectorEvent> event = intake.record(connector, OdooPickingMapper.TOPIC,
                        order.externalId(), order.externalNumber(), payload, order.updatedAt());
                if (event.isEmpty()) {
                    duplicates++;
                } else {
                    ConnectorEventStatus status = intake.process(connector, event.get().id(), order, scope,
                            bound.principal().id()).status();
                    switch (status) {
                        case CREATED -> created++;
                        case UPDATED, UNCHANGED -> updated++;
                        case HELD -> held++;
                        case SKIPPED -> skipped++;
                        default -> failed++;
                    }
                }
            } catch (RuntimeException unreadable) {
                failed++;
                log.warn("Odoo connector {} could not map delivery {}", connector.id(), picking.get("id"), unreadable);
            }
            if (writeDate != null) {
                cursor = writeDate;
            }
        }

        int writtenBack = connector.odooWriteBack() ? writeBack(connector, scope, session) : 0;
        return new PollResult(pickings.size(), created, updated, held, skipped, failed, duplicates, writtenBack, cursor,
                null);
    }

    /** The stored payload: the picking with its partner, its own moves and their products. */
    private ObjectNode document(JsonNode picking, Map<Integer, JsonNode> partners, List<JsonNode> moves,
            Map<Integer, JsonNode> products) {
        ObjectNode document = json.createObjectNode();
        document.set("picking", picking);
        Integer partnerId = ConnectorJson.many2oneId(picking, "partner_id");
        if (partnerId != null && partners.containsKey(partnerId)) {
            document.set("partner", partners.get(partnerId));
        }
        int pickingId = picking.get("id").asInt();
        ArrayNode ownMoves = document.putArray("moves");
        ArrayNode ownProducts = document.putArray("products");
        Set<Integer> seen = new LinkedHashSet<>();
        for (JsonNode move : moves) {
            if (!Integer.valueOf(pickingId).equals(ConnectorJson.many2oneId(move, "picking_id"))) {
                continue;
            }
            ownMoves.add(move);
            Integer productId = ConnectorJson.many2oneId(move, "product_id");
            if (productId != null && seen.add(productId) && products.containsKey(productId)) {
                ownProducts.add(products.get(productId));
            }
        }
        return document;
    }

    /**
     * The optional write-back: a note on each delivery whose order TMS registered (with the customer
     * tracking link) and, later, on each that TMS saw delivered. Best effort: a failure leaves the event
     * unmarked and the next poll tries again.
     */
    private int writeBack(OrderConnector connector, CompanyScope scope, OdooGateway.Session session) {
        int written = 0;
        for (OrderConnectorEvent event : events.pendingRegistrationWriteBack(scope.companyId(), connector.id(),
                PageRequest.of(0, WRITE_BACK_BATCH))) {
            Integer pickingId = parseId(event.externalId());
            if (pickingId == null) {
                continue;
            }
            Optional<TrackingLinkIssuerPort.IssuedLink> link = transactions.execute(
                    status -> trackingLinks.issueForNotification(scope.companyId(), event.orderId()));
            String body = "<p>Pedido de transporte <b>" + HtmlUtils.htmlEscape(event.orderNumber())
                    + "</b> registrado en TMS by EBIM.</p>"
                    + (link == null || link.isEmpty() ? ""
                            : "<p>Seguimiento para el cliente: " + HtmlUtils.htmlEscape(publicBaseUrl + link.get().path())
                                    + "</p>");
            odoo.postNote(session, PICKING, pickingId, body);
            markWrittenBack(scope, event.id(), false);
            written++;
        }

        List<OrderConnectorEvent> announced = events.pendingDeliveryWriteBack(scope.companyId(), connector.id(),
                PageRequest.of(0, WRITE_BACK_BATCH));
        if (announced.isEmpty()) {
            return written;
        }
        Map<UUID, OrderFulfillmentStatus> statuses = fulfillment.fulfillmentOf(
                announced.stream().map(OrderConnectorEvent::orderId).collect(Collectors.toSet()), scope.companyId());
        for (OrderConnectorEvent event : announced) {
            OrderFulfillmentStatus status = statuses.get(event.orderId());
            Integer pickingId = parseId(event.externalId());
            if (pickingId == null || status == null
                    || (status != OrderFulfillmentStatus.DELIVERED && status != OrderFulfillmentStatus.PARTIALLY_DELIVERED)) {
                continue;
            }
            String verb = status == OrderFulfillmentStatus.DELIVERED ? "entregado" : "entregado parcialmente";
            odoo.postNote(session, PICKING, pickingId, "<p>Pedido de transporte <b>"
                    + HtmlUtils.htmlEscape(event.orderNumber()) + "</b> " + verb + " según TMS by EBIM.</p>");
            markWrittenBack(scope, event.id(), true);
            written++;
        }
        return written;
    }

    private void markWrittenBack(CompanyScope scope, UUID eventId, boolean delivered) {
        transactions.executeWithoutResult(status -> events.findByIdAndCompanyId(eventId, scope.companyId())
                .ifPresent(event -> {
                    if (delivered) {
                        event.markDeliveredWrittenBack(OffsetDateTime.now(clock));
                    } else {
                        event.markWrittenBack(OffsetDateTime.now(clock));
                    }
                    events.saveAndFlush(event);
                }));
    }

    private void recordPoll(CompanyScope scope, OrderConnector connector, String cursor, String error) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        String clipped = error == null ? null : error.length() <= MAX_ERROR ? error : error.substring(0, MAX_ERROR);
        SystemJobAuthentication.runAs(scope, OrderConnectorRuntime.LABEL_PREFIX + connector.id(), () -> transactions.execute(
                status -> connectors.recordPoll(connector.id(), scope.companyId(), cursor, now.plus(interval), now,
                        clipped)));
    }

    private static Map<Integer, JsonNode> byId(List<JsonNode> rows) {
        Map<Integer, JsonNode> map = new HashMap<>();
        for (JsonNode row : rows) {
            JsonNode id = row.get("id");
            if (id != null && id.isNumber()) {
                map.put(id.asInt(), row);
            }
        }
        return map;
    }

    private static List<Integer> ids(List<JsonNode> rows, String many2one) {
        Set<Integer> ids = new LinkedHashSet<>();
        for (JsonNode row : rows) {
            Integer id = ConnectorJson.many2oneId(row, many2one);
            if (id != null) {
                ids.add(id);
            }
        }
        return List.copyOf(ids);
    }

    private static Integer parseId(String value) {
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException notOdoo) {
            return null;
        }
    }
}
