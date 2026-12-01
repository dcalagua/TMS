package com.ebim.tms.integration.connector.application;

import com.ebim.tms.integration.application.WebhookSecretVault;
import com.ebim.tms.integration.connector.domain.ConnectorEventStatus;
import com.ebim.tms.integration.connector.domain.OrderConnector;
import com.ebim.tms.integration.connector.domain.OrderConnectorEvent;
import com.ebim.tms.integration.connector.domain.OrderConnectorType;
import com.ebim.tms.integration.connector.infrastructure.OrderConnectorDirectory;
import com.ebim.tms.integration.connector.infrastructure.OrderConnectorEventRepository;
import com.ebim.tms.integration.connector.infrastructure.OrderConnectorRepository;
import com.ebim.tms.shared.reference.TrackingLinkIssuerPort;
import com.ebim.tms.shared.security.CommercialAccessSuspendedException;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.SystemJobAuthentication;
import com.ebim.tms.shared.security.TenantSuspendedException;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Pulls open sales orders (or deliveries) from SAP Business One Service Layer for the SAP B1 connectors
 * (ADR-038 addendum, V92). The same shape as {@link OdooPollService}:
 *
 * <ol>
 *   <li><b>Claim</b> - {@link OrderConnectorDirectory#claimDuePolls} leases due SAP B1 connectors
 *       {@code FOR UPDATE SKIP LOCKED}; two instances never poll the same Service Layer.</li>
 *   <li><b>Per connector, in its company</b> - suspension and commercial access first (ADR-021, ADR-017: a
 *       suspended tenant is not polled and its cursor does not move); then {@code Login}, the pages of
 *       {@code GET <Orders|DeliveryNotes>?$select=...&$filter=(DocumentStatus eq 'bost_Open' or Cancelled eq
 *       'tYES') and (UpdateDate, UpdateTime) >= cursor&$orderby=UpdateDate,UpdateTime,DocEntry}, the business
 *       partners of each page in one call, and {@code Logout} - always, even after a failure. An expired
 *       session is renewed once by the gateway. Equal timestamps are re-read and recognised as duplicates by
 *       the event key, so none is lost at a page boundary.</li>
 *   <li><b>Each document</b> - stored as the event payload with its partner, mapped
 *       ({@link SapB1DocumentMapper}) and applied by {@link OrderConnectorIntakeService} as the connector's
 *       credential. A cancelled document holds the order (ADR-025 D-03).</li>
 *   <li><b>Write-back</b> (opt-in) - the customer tracking link (ADR-029) into a user-defined field TMS owns,
 *       or appended to {@code Comments} without ever overwriting what a person wrote there.</li>
 * </ol>
 */
@Service
public class SapB1PollService {

    private static final Logger log = LoggerFactory.getLogger(SapB1PollService.class);

    /**
     * What is read of a document. Not {@code Comments}: TMS does not use it, and its own write-back changes it -
     * reading it would make every written-back document look like a new version of itself.
     */
    static final String DOCUMENT_FIELDS = "DocEntry,DocNum,CardCode,CardName,NumAtCard,DocDate,DocDueDate,"
            + "CreationDate,UpdateDate,UpdateTime,DocumentStatus,Cancelled,ShipToCode,Address2,"
            + "AddressExtension,DocumentLines";
    static final String PARTNER_FIELDS = "CardCode,CardName,Phone1,Cellular,EmailAddress";

    /** B1's {@code Comments} is 254 characters; an addition that does not fit is not written. */
    static final int COMMENTS_MAX = 254;

    private static final int WRITE_BACK_BATCH = 20;
    private static final int MAX_ERROR = 1000;

    private final OrderConnectorDirectory directory;
    private final OrderConnectorRuntime runtime;
    private final OrderConnectorIntakeService intake;
    private final OrderConnectorRepository connectors;
    private final OrderConnectorEventRepository events;
    private final SapB1Gateway sapb1;
    private final WebhookSecretVault vault;
    private final TrackingLinkIssuerPort trackingLinks;
    private final ObjectMapper json;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final Duration interval;
    private final Duration lease;
    private final int claimSize;
    private final int pageSize;
    private final int maxPages;
    private final String publicBaseUrl;

    public SapB1PollService(OrderConnectorDirectory directory, OrderConnectorRuntime runtime,
            OrderConnectorIntakeService intake, OrderConnectorRepository connectors,
            OrderConnectorEventRepository events, SapB1Gateway sapb1, WebhookSecretVault vault,
            TrackingLinkIssuerPort trackingLinks, ObjectMapper json, PlatformTransactionManager transactionManager,
            Clock clock,
            @Value("${tms.connectors.sapb1.poll-interval:5m}") Duration interval,
            @Value("${tms.connectors.sapb1.lease:10m}") Duration lease,
            @Value("${tms.connectors.sapb1.claim-size:10}") int claimSize,
            @Value("${tms.connectors.sapb1.page-size:50}") int pageSize,
            @Value("${tms.connectors.sapb1.max-pages:10}") int maxPages,
            @Value("${tms.customer-notifications.public-base-url:http://localhost:5173}") String publicBaseUrl) {
        this.directory = directory;
        this.runtime = runtime;
        this.intake = intake;
        this.connectors = connectors;
        this.events = events;
        this.sapb1 = sapb1;
        this.vault = vault;
        this.trackingLinks = trackingLinks;
        this.json = json;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.interval = interval;
        this.lease = lease;
        this.claimSize = Math.max(1, claimSize);
        this.pageSize = Math.max(1, Math.min(pageSize, 500));
        this.maxPages = Math.max(1, Math.min(maxPages, 100));
        this.publicBaseUrl = publicBaseUrl == null ? "" : publicBaseUrl.replaceAll("/+$", "");
    }

    /** The scheduler's pass: every due SAP B1 connector of every company, each in its own company. */
    public int pollDue() {
        int polled = 0;
        for (OrderConnectorDirectory.DuePoll due : directory.claimDuePolls(OrderConnectorType.SAP_B1, claimSize,
                lease)) {
            try {
                Optional<OrderConnectorRuntime.Bound> bound = runtime.bind(due.id(), due.companyId());
                if (bound.isEmpty()) {
                    continue; // inactive company or revoked credential: stays leased, re-examined later
                }
                pollBound(bound.get());
                polled++;
            } catch (RuntimeException failure) {
                log.error("SAP B1 poll of connector {} failed; the next pass retries", due.id(), failure);
            }
        }
        return polled;
    }

    /** "Sincronizar ahora": one connector, on a person's request, by the same rules as the schedule. */
    public ConnectorPollResult pollNow(OrderConnectorRuntime.Bound bound) {
        return pollBound(bound);
    }

    /** "Probar conexión": logs in, counts the open documents of the configured kind, logs out. */
    public ConnectionTestView test(OrderConnector connector) {
        SapB1Gateway.Session session;
        try {
            session = sapb1.login(endpoint(connector), vault.open(connector.secretCiphertext()));
        } catch (SapB1Gateway.SapB1Exception failed) {
            return new ConnectionTestView(false, failed.getMessage(), null);
        }
        try {
            int open = sapb1.count(session, SapB1DocumentMapper.entitySet(connector.sapb1Document())
                    + "/$count?$filter=DocumentStatus eq 'bost_Open'");
            return new ConnectionTestView(true, "Conexión correcta con SAP Business One (" + connector.sapb1CompanyDb()
                    + ").", open);
        } catch (SapB1Gateway.SapB1Exception failed) {
            return new ConnectionTestView(false, failed.getMessage(), null);
        } finally {
            sapb1.logout(session);
        }
    }

    private ConnectorPollResult pollBound(OrderConnectorRuntime.Bound bound) {
        CompanyScope scope = bound.scope();
        OrderConnector connector = bound.connector();
        try {
            runtime.requireOperational(scope);
        } catch (TenantSuspendedException | CommercialAccessSuspendedException suspended) {
            // Not polled, cursor untouched: what B1 has will still be there when the tenant is lifted.
            recordPoll(scope, connector, null, "Empresa suspendida: no se sincroniza mientras dure la suspensión.");
            return ConnectorPollResult.failed("TENANT_SUSPENDED");
        }
        return runtime.runAs(bound, () -> {
            try {
                ConnectorPollResult result = poll(bound);
                recordPoll(scope, connector, result.cursor(), result.error());
                return result;
            } catch (SapB1Gateway.SapB1Exception unreachable) {
                recordPoll(scope, connector, null, unreachable.getMessage());
                return ConnectorPollResult.failed(unreachable.getMessage());
            }
        });
    }

    private ConnectorPollResult poll(OrderConnectorRuntime.Bound bound) {
        OrderConnector connector = bound.connector();
        CompanyScope scope = bound.scope();
        String entitySet = SapB1DocumentMapper.entitySet(connector.sapb1Document());
        SapB1Gateway.Session session = sapb1.login(endpoint(connector), vault.open(connector.secretCiphertext()));

        int read = 0;
        int created = 0;
        int updated = 0;
        int held = 0;
        int skipped = 0;
        int failed = 0;
        int duplicates = 0;
        int writtenBack = 0;
        String cursor = connector.pollCursor();
        String error = null;
        try {
            String next = query(entitySet, cursor);
            int pages = 0;
            while (next != null && pages < maxPages) {
                SapB1Gateway.Page page = sapb1.page(session, next, pageSize);
                pages++;
                Map<String, JsonNode> partners = partners(session, page.rows());
                for (JsonNode document : page.rows()) {
                    read++;
                    ObjectNode envelope = json.createObjectNode();
                    envelope.put("kind", entitySet);
                    envelope.set("document", document);
                    String cardCode = ConnectorJson.text(document, "CardCode");
                    if (cardCode != null && partners.containsKey(cardCode)) {
                        envelope.set("partner", partners.get(cardCode));
                    }
                    try {
                        ConnectorOrder order = SapB1DocumentMapper.map(envelope, scope.zoneId());
                        Optional<OrderConnectorEvent> event = intake.record(connector, entitySet, order.externalId(),
                                order.externalNumber(), json.writeValueAsString(envelope), order.updatedAt());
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
                        log.warn("SAP B1 connector {} could not map document {}", connector.id(),
                                document.get("DocEntry"), unreadable);
                    }
                    String reached = SapB1DocumentMapper.cursorOf(document);
                    if (reached != null) {
                        cursor = reached;
                    }
                }
                next = page.nextLink();
            }
            if (connector.sapb1WriteBack()) {
                writtenBack = writeBack(connector, scope, session, entitySet);
            }
        } catch (SapB1Gateway.SapB1Exception midway) {
            // What was applied stays applied and the cursor keeps what was reached; the error is shown.
            error = midway.getMessage();
        } finally {
            sapb1.logout(session);
        }
        return new ConnectorPollResult(read, created, updated, held, skipped, failed, duplicates, writtenBack, cursor,
                error);
    }

    /**
     * The entity-set query from the cursor ({@code 2026-11-28|15:05:47}): documents updated at or after it,
     * oldest first. The cursor is TMS's own value, re-parsed here so nothing else can reach the filter.
     */
    static String query(String entitySet, String cursor) {
        StringBuilder filter = new StringBuilder("(DocumentStatus eq 'bost_Open' or Cancelled eq 'tYES')");
        if (cursor != null) {
            String[] parts = cursor.split("\\|", 2);
            try {
                LocalDate day = LocalDate.parse(parts[0]);
                String time = parts.length > 1 ? LocalTime.parse(parts[1]).toString() : "00:00";
                if (time.length() == 5) {
                    time = time + ":00";
                }
                filter.append(" and (UpdateDate gt '").append(day).append("' or (UpdateDate eq '").append(day)
                        .append("' and UpdateTime ge '").append(time).append("'))");
            } catch (DateTimeParseException ignored) {
                // An unreadable cursor reads from the beginning: duplicates are recognised, nothing is lost.
            }
        }
        return entitySet + "?$select=" + DOCUMENT_FIELDS + "&$filter=" + filter
                + "&$orderby=UpdateDate asc,UpdateTime asc,DocEntry asc";
    }

    /** The business partners of one page, in one call. */
    private Map<String, JsonNode> partners(SapB1Gateway.Session session, List<JsonNode> documents) {
        Set<String> codes = new LinkedHashSet<>();
        for (JsonNode document : documents) {
            String code = ConnectorJson.text(document, "CardCode");
            if (code != null) {
                codes.add(code);
            }
        }
        Map<String, JsonNode> byCode = new HashMap<>();
        if (codes.isEmpty()) {
            return byCode;
        }
        String filter = codes.stream().map(code -> "CardCode eq '" + code.replace("'", "''") + "'")
                .collect(Collectors.joining(" or "));
        SapB1Gateway.Page page = sapb1.page(session, "BusinessPartners?$select=" + PARTNER_FIELDS + "&$filter="
                + filter, codes.size());
        for (JsonNode partner : page.rows()) {
            String code = ConnectorJson.text(partner, "CardCode");
            if (code != null) {
                byCode.put(code, partner);
            }
        }
        return byCode;
    }

    /**
     * The optional write-back: the customer tracking link of each order TMS created, into the document. A
     * user-defined field is TMS's to write; {@code Comments} belongs to people, so the link is appended and,
     * when it does not fit in B1's 254 characters, not written at all. Best effort per document: a refusal
     * leaves that event unmarked and the next poll tries again.
     */
    private int writeBack(OrderConnector connector, CompanyScope scope, SapB1Gateway.Session session,
            String entitySet) {
        int written = 0;
        for (OrderConnectorEvent event : events.pendingRegistrationWriteBack(scope.companyId(), connector.id(),
                PageRequest.of(0, WRITE_BACK_BATCH))) {
            Long docEntry = parseId(event.externalId());
            if (docEntry == null) {
                continue;
            }
            Optional<TrackingLinkIssuerPort.IssuedLink> link = transactions.execute(
                    status -> trackingLinks.issueForNotification(scope.companyId(), event.orderId()));
            String url = link == null || link.isEmpty() ? null : publicBaseUrl + link.get().path();
            String entity = entitySet + "(" + docEntry + ")";
            try {
                if (connector.sapb1WriteBackField() != null) {
                    sapb1.patch(session, entity, Map.of(connector.sapb1WriteBackField(),
                            url == null ? "TMS " + event.orderNumber() : url));
                } else {
                    String addition = "TMS " + event.orderNumber() + (url == null ? "" : ": " + url);
                    String comments = ConnectorJson.text(sapb1.get(session, entity + "?$select=Comments"), "Comments");
                    if (comments == null || !comments.contains("TMS " + event.orderNumber())) {
                        String merged = comments == null ? addition : comments + " | " + addition;
                        if (merged.length() > COMMENTS_MAX) {
                            log.warn("SAP B1 connector {}: the tracking link of {} does not fit in Comments of {}; "
                                    + "not written (use a user-defined field)", connector.id(), event.orderNumber(),
                                    entity);
                        } else {
                            sapb1.patch(session, entity, Map.of("Comments", merged));
                        }
                    }
                }
                markWrittenBack(scope, event.id());
                written++;
            } catch (SapB1Gateway.SapB1Exception refused) {
                log.warn("SAP B1 connector {} could not write back {}: {}", connector.id(), entity, refused.getMessage());
            }
        }
        return written;
    }

    static SapB1Gateway.Endpoint endpoint(OrderConnector connector) {
        return new SapB1Gateway.Endpoint(connector.sapb1BaseUrl(), connector.sapb1CompanyDb(),
                connector.sapb1Username(), connector.sapb1TlsSha256());
    }

    private void markWrittenBack(CompanyScope scope, UUID eventId) {
        transactions.executeWithoutResult(status -> events.findByIdAndCompanyId(eventId, scope.companyId())
                .ifPresent(event -> {
                    event.markWrittenBack(OffsetDateTime.now(clock));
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

    private static Long parseId(String value) {
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException notB1) {
            return null;
        }
    }
}
