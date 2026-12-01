package com.ebim.tms.integration.connector.application;

import com.ebim.tms.integration.application.IntegrationClientRequest;
import com.ebim.tms.integration.application.IntegrationClientSecretView;
import com.ebim.tms.integration.application.IntegrationClientService;
import com.ebim.tms.integration.application.WebhookSecretVault;
import com.ebim.tms.integration.application.WebhookTargetPolicy;
import com.ebim.tms.integration.connector.domain.ConnectorEventStatus;
import com.ebim.tms.integration.connector.domain.OrderConnector;
import com.ebim.tms.integration.connector.domain.OrderConnectorEvent;
import com.ebim.tms.integration.connector.domain.OrderConnectorType;
import com.ebim.tms.integration.connector.infrastructure.OrderConnectorEventRepository;
import com.ebim.tms.integration.connector.infrastructure.OrderConnectorRepository;
import com.ebim.tms.integration.domain.IntegrationScope;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.PageQuery;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditAction;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.audit.AuditAggregateType;
import com.ebim.tms.shared.audit.AuditRecorder;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.OriginLookupPort;
import com.ebim.tms.shared.security.CompanyScope;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * The settings screen behind «Conectores de pedidos» (ADR-038): create, configure, switch on and off,
 * test, sync, read the event log and retry a failed event.
 *
 * <p>Guarded by {@code integration.client:read|manage}: a connector is an integration credential with a
 * mapping on top. Creating one <b>issues a credential</b> (through {@link IntegrationClientService}, so it
 * is audited and listed like any other) whose secret nobody ever sees - the connector authenticates by the
 * shop's signature or the Odoo key, and acts as that credential: attribution, scopes, and a revoke switch
 * an administrator already knows how to use.
 *
 * <p>Like the credential itself, configuring a connector is a person's act ({@code requireAppUserId}).
 */
@Service
public class OrderConnectorService {

    /** What a connector may do with its credential: write orders and the destinations they need. */
    static final Set<String> CONNECTOR_SCOPES =
            Set.of(IntegrationScope.ORDER_WRITE.code(), IntegrationScope.LOCATION_WRITE.code());

    private static final Set<String> PRIORITIES = Set.of("LOW", "NORMAL", "HIGH", "URGENT");
    private static final int MIN_SECRET_LENGTH = 8;

    private final OrderConnectorRepository connectors;
    private final OrderConnectorEventRepository events;
    private final IntegrationClientService clientService;
    private final OriginLookupPort origins;
    private final WebhookSecretVault vault;
    private final WebhookTargetPolicy targetPolicy;
    private final OrderConnectorRuntime runtime;
    private final OrderConnectorIntakeService intake;
    private final OdooPollService polls;
    private final OdooGateway odoo;
    private final AuditActorProvider actors;
    private final AuditRecorder audit;
    private final ObjectMapper json;
    private final String publicApiBaseUrl;

    public OrderConnectorService(OrderConnectorRepository connectors, OrderConnectorEventRepository events,
            IntegrationClientService clientService, OriginLookupPort origins, WebhookSecretVault vault,
            WebhookTargetPolicy targetPolicy, OrderConnectorRuntime runtime, OrderConnectorIntakeService intake,
            OdooPollService polls, OdooGateway odoo, AuditActorProvider actors, AuditRecorder audit, ObjectMapper json,
            @Value("${tms.connectors.public-api-base-url:}") String publicApiBaseUrl) {
        this.connectors = connectors;
        this.events = events;
        this.clientService = clientService;
        this.origins = origins;
        this.vault = vault;
        this.targetPolicy = targetPolicy;
        this.runtime = runtime;
        this.intake = intake;
        this.polls = polls;
        this.odoo = odoo;
        this.actors = actors;
        this.audit = audit;
        this.json = json;
        this.publicApiBaseUrl = publicApiBaseUrl;
    }

    @Transactional(readOnly = true)
    public List<OrderConnectorView> list(CompanyScope scope) {
        List<OrderConnector> all = connectors.findByCompanyIdOrderByNameAsc(scope.companyId());
        Map<UUID, MasterReference> originsById = origins.findAllInCompany(
                all.stream().map(OrderConnector::originId).collect(Collectors.toSet()), scope.companyId());
        return all.stream().map(connector -> view(connector, originsById)).toList();
    }

    @Transactional(readOnly = true)
    public OrderConnectorView get(CompanyScope scope, UUID id) {
        return view(scope, find(scope, id));
    }

    @Transactional
    public OrderConnectorView create(CompanyScope scope, OrderConnectorRequest request) {
        OrderConnectorType type = parseType(request.type());
        String name = request.name().strip();
        if (connectors.existsByCompanyIdAndName(scope.companyId(), name)) {
            throw new ConflictException("Ya existe un conector llamado '" + name + "' en esta empresa.");
        }
        UUID actor = actors.requireAppUserId();
        UUID originId = requireOrigin(scope, request.originId());

        IntegrationClientSecretView credential = clientService.create(scope, new IntegrationClientRequest(
                credentialName(type, name),
                "Credencial interna del conector de pedidos «" + name + "» (ADR-038). Su secreto no se usa: el "
                        + "conector se autentica con la firma de la tienda o la clave de Odoo. Revocarla detiene el conector.",
                CONNECTOR_SCOPES, null));

        String externalSource = type.sourcePrefix() + "-"
                + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
        OrderConnector connector = new OrderConnector(scope.companyId(), type, name, externalSource,
                credential.client().id(), originId, actor);
        apply(connector, request, type, name, originId, actor);
        replaceSecretIfGiven(connector, request.secret(), actor);
        if (Boolean.TRUE.equals(request.enabled())) {
            enable(connector, actor);
        }
        OrderConnector saved = connectors.saveAndFlush(connector);
        audit.record(scope, AuditAggregateType.INTEGRATION_CLIENT, saved.integrationClientId(), AuditAction.CREATE,
                auditDetail(saved));
        return view(scope, saved);
    }

    @Transactional
    public OrderConnectorView update(CompanyScope scope, UUID id, OrderConnectorRequest request) {
        OrderConnector connector = find(scope, id);
        requireVersion(connector, request.version());
        String name = request.name().strip();
        if (connectors.existsByCompanyIdAndNameAndIdNot(scope.companyId(), name, id)) {
            throw new ConflictException("Ya existe un conector llamado '" + name + "' en esta empresa.");
        }
        UUID actor = actors.requireAppUserId();
        UUID originId = requireOrigin(scope, request.originId());
        String previousOdooUrl = connector.odooBaseUrl();
        boolean hadSecret = connector.hasSecret();
        apply(connector, request, connector.type(), name, originId, actor);
        // Security review 2026-11-30, NS-07: the API key is write-only, but the next test or poll sends it to
        // whatever URL the connector names; pointing it at another server therefore takes the key again.
        if (connector.type() == OrderConnectorType.ODOO && hadSecret
                && !Objects.equals(previousOdooUrl, connector.odooBaseUrl())
                && (request.secret() == null || request.secret().isBlank())) {
            throw new InvalidRequestException("Cambiar la URL de Odoo exige volver a ingresar la clave de API.");
        }
        replaceSecretIfGiven(connector, request.secret(), actor);
        if (request.enabled() != null && request.enabled() != connector.enabled()) {
            if (request.enabled()) {
                enable(connector, actor);
            } else {
                connector.setEnabled(false, actor);
            }
        }
        OrderConnector saved = save(connector);
        audit.record(scope, AuditAggregateType.INTEGRATION_CLIENT, saved.integrationClientId(), AuditAction.UPDATE,
                auditDetail(saved));
        return view(scope, saved);
    }

    @Transactional
    public OrderConnectorView setEnabled(CompanyScope scope, UUID id, boolean enabled, Long version) {
        OrderConnector connector = find(scope, id);
        requireVersion(connector, version);
        UUID actor = actors.requireAppUserId();
        if (enabled) {
            enable(connector, actor);
        } else {
            connector.setEnabled(false, actor);
        }
        OrderConnector saved = save(connector);
        audit.record(scope, AuditAggregateType.INTEGRATION_CLIENT, saved.integrationClientId(),
                enabled ? AuditAction.ACTIVATE : AuditAction.DEACTIVATE, auditDetail(saved));
        return view(scope, saved);
    }

    /** "Probar conexión": logs in to Odoo and counts what would be read; for a shop, reports the last delivery. */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ConnectionTestView test(CompanyScope scope, UUID id) {
        OrderConnector connector = connectors.findByIdAndCompanyId(id, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Order connector not found."));
        if (!connector.hasSecret()) {
            return new ConnectionTestView(false, "Falta la clave del conector.", null);
        }
        if (connector.type().isWebhook()) {
            return connector.lastEventAt() == null
                    ? new ConnectionTestView(false, "Aún no llegó ningún webhook firmado. Crea el webhook en la tienda "
                            + "con la URL y la clave de este conector, y haz un pedido de prueba.", null)
                    : new ConnectionTestView(true, "Último webhook recibido: " + connector.lastEventAt() + ".", null);
        }
        try {
            OdooGateway.Session session = odoo.authenticate(connector.odooBaseUrl(), connector.odooDatabase(),
                    connector.odooUsername(), vault.open(connector.secretCiphertext()));
            List<Object> domain = new java.util.ArrayList<>();
            domain.add(List.of("picking_type_code", "=", "outgoing"));
            Set<String> states = connector.acceptStatusSet();
            if (!states.isEmpty()) {
                domain.add(List.of("state", "in", List.copyOf(states)));
            }
            int pending = odoo.searchCount(session, OdooPollService.PICKING, domain);
            return new ConnectionTestView(true, "Conexión correcta con Odoo (usuario " + session.uid() + ").", pending);
        } catch (OdooGateway.OdooException failed) {
            return new ConnectionTestView(false, failed.getMessage(), null);
        }
    }

    /** "Sincronizar ahora" (Odoo): one poll, now, as the connector's credential. */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public OdooPollService.PollResult syncNow(CompanyScope scope, UUID id) {
        OrderConnectorRuntime.Bound bound = bind(scope, id);
        if (bound.connector().type() != OrderConnectorType.ODOO) {
            throw new InvalidRequestException("Solo un conector de Odoo se sincroniza desde TMS; las tiendas envían webhooks.");
        }
        if (!bound.connector().enabled()) {
            throw new ConflictException("Activa el conector antes de sincronizarlo.");
        }
        return polls.pollNow(bound);
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderConnectorEventView> events(CompanyScope scope, UUID connectorId, String status,
            PageQuery pageQuery) {
        find(scope, connectorId);
        PageRequest page = PageRequest.of(pageQuery.pageNumber(), pageQuery.pageSize(),
                Sort.by(Sort.Direction.DESC, "receivedAt"));
        Page<OrderConnectorEvent> found = status == null || status.isBlank()
                ? events.findByCompanyIdAndConnectorId(scope.companyId(), connectorId, page)
                : events.findByCompanyIdAndConnectorIdAndStatus(scope.companyId(), connectorId, parseStatus(status), page);
        return new PageResponse<>(found.getContent().stream().map(OrderConnectorEventView::of).toList(),
                pageQuery.pageNumber(), pageQuery.pageSize(), found.getTotalElements());
    }

    /**
     * Re-applies a {@code FAILED} event from its stored payload - after the origin was fixed, a missing
     * default country was set, a destination was reactivated. As the connector's credential, by the same
     * rules as the first time.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public OrderConnectorEventView retry(CompanyScope scope, UUID connectorId, UUID eventId) {
        OrderConnectorRuntime.Bound bound = bind(scope, connectorId);
        OrderConnectorEvent event = events.findByIdAndCompanyId(eventId, scope.companyId())
                .filter(found -> found.connectorId().equals(connectorId))
                .orElseThrow(() -> new ResourceNotFoundException("Connector event not found."));
        if (event.status() != ConnectorEventStatus.FAILED || event.payload() == null) {
            throw new ConflictException("Solo se reintenta un evento FALLIDO que conserva su contenido.");
        }
        runtime.requireOperational(bound.scope());
        ConnectorOrder order;
        try {
            order = switch (bound.connector().type()) {
                case SHOPIFY, WOOCOMMERCE -> CommerceWebhookService.map(bound.connector().type(), event.topic(),
                        json.readTree(event.payload()));
                case ODOO -> OdooPickingMapper.map(json.readTree(event.payload()), bound.scope().zoneId());
            };
        } catch (JacksonException | InvalidRequestException unreadable) {
            OrderConnectorEvent failed = runtime.runAs(bound, () -> intake.fail(bound.scope(), eventId,
                    "El contenido guardado no se puede leer como un pedido."));
            return OrderConnectorEventView.of(failed);
        }
        OrderConnectorEvent done = runtime.runAs(bound,
                () -> intake.process(bound.connector(), eventId, order, bound.scope(), bound.principal().id()));
        return OrderConnectorEventView.of(done);
    }

    /** Where an order came from, if a connector wrote it. Empty list otherwise. */
    @Transactional(readOnly = true)
    public List<OrderSourceView> sourceOf(CompanyScope scope, UUID orderId) {
        Optional<OrderConnectorEvent> event = events.findFirstByCompanyIdAndOrderIdOrderByReceivedAtDesc(
                scope.companyId(), orderId);
        if (event.isEmpty()) {
            return List.of();
        }
        OrderConnector connector = connectors.findByIdAndCompanyId(event.get().connectorId(), scope.companyId())
                .orElse(null);
        if (connector == null) {
            return List.of();
        }
        return List.of(new OrderSourceView(connector.id(), connector.name(), connector.type().name(),
                event.get().externalId(), event.get().externalNumber(), event.get().status().name(),
                event.get().receivedAt()));
    }

    // --- rules -----------------------------------------------------------------------------------

    private void apply(OrderConnector connector, OrderConnectorRequest request, OrderConnectorType type, String name,
            UUID originId, UUID actor) {
        String priority = request.defaultPriority() == null || request.defaultPriority().isBlank() ? "NORMAL"
                : request.defaultPriority().strip().toUpperCase(Locale.ROOT);
        if (!PRIORITIES.contains(priority)) {
            throw new InvalidRequestException("defaultPriority debe ser uno de " + PRIORITIES + ".");
        }
        String country = request.defaultCountry() == null || request.defaultCountry().isBlank() ? null
                : request.defaultCountry().strip().toUpperCase(Locale.ROOT);
        if (country != null && !country.matches("[A-Z]{2}")) {
            throw new InvalidRequestException("defaultCountry es un código ISO de dos letras, p. ej. PE o EC.");
        }
        String accept = request.acceptStatuses() == null ? connector.acceptStatuses() : statuses(request.acceptStatuses());
        String cancel = request.cancelStatuses() == null ? connector.cancelStatuses() : statuses(request.cancelStatuses());
        connector.configure(name, originId, priority,
                request.serviceDateOffsetDays() == null ? connector.serviceDateOffsetDays() : request.serviceDateOffsetDays(),
                Boolean.TRUE.equals(request.markReadyForPlanning()), country,
                Boolean.TRUE.equals(request.geocodeDestinations()), accept, cancel, actor);
        if (type == OrderConnectorType.ODOO) {
            String url = required(request.odooBaseUrl(), "odooBaseUrl");
            try {
                url = targetPolicy.requireAllowed(url);
            } catch (InvalidRequestException refused) {
                throw new InvalidRequestException(refused.getMessage().replace("targetUrl", "odooBaseUrl"));
            }
            connector.configureOdoo(url, required(request.odooDatabase(), "odooDatabase"),
                    required(request.odooUsername(), "odooUsername"), Boolean.TRUE.equals(request.odooWriteBack()), actor);
        }
    }

    private void replaceSecretIfGiven(OrderConnector connector, String secret, UUID actor) {
        if (secret == null || secret.isBlank()) {
            return;
        }
        String value = secret.strip();
        if (value.length() < MIN_SECRET_LENGTH) {
            throw new InvalidRequestException("La clave debe tener al menos " + MIN_SECRET_LENGTH + " caracteres.");
        }
        WebhookSecretVault.SealedSecret sealed = vault.sealWithHint(value);
        connector.replaceSecret(sealed.ciphertext(), sealed.algorithm(), sealed.hint(), actor);
    }

    private static void enable(OrderConnector connector, UUID actor) {
        if (!connector.hasSecret()) {
            throw new ConflictException("Guarda la clave del conector antes de activarlo.");
        }
        connector.setEnabled(true, actor);
    }

    private UUID requireOrigin(CompanyScope scope, UUID originId) {
        return origins.findActiveInCompany(originId, scope.companyId())
                .map(MasterReference::id)
                .orElseThrow(() -> new InvalidRequestException("originId no es un origen activo de esta empresa."));
    }

    private OrderConnectorRuntime.Bound bind(CompanyScope scope, UUID id) {
        find(scope, id);
        return runtime.bind(id, scope.companyId()).orElseThrow(() -> new ConflictException(
                "La credencial del conector está desactivada o revocada; el conector no puede actuar."));
    }

    private OrderConnector find(CompanyScope scope, UUID id) {
        return connectors.findByIdAndCompanyId(id, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Order connector not found."));
    }

    private OrderConnector save(OrderConnector connector) {
        try {
            return connectors.saveAndFlush(connector);
        } catch (ObjectOptimisticLockingFailureException raced) {
            throw new ConflictException("Otra persona cambió el conector. Recarga y vuelve a intentarlo.");
        }
    }

    private static void requireVersion(OrderConnector connector, Long version) {
        if (version != null && version != connector.version()) {
            throw new ConflictException("Otra persona cambió el conector. Recarga y vuelve a intentarlo.");
        }
    }

    private OrderConnectorView view(CompanyScope scope, OrderConnector connector) {
        return view(connector, origins.findAllInCompany(Set.of(connector.originId()), scope.companyId()));
    }

    private OrderConnectorView view(OrderConnector connector, Map<UUID, MasterReference> originsById) {
        MasterReference origin = originsById.get(connector.originId());
        return OrderConnectorView.of(connector, origin == null ? null : origin.code(), publicApiBaseUrl);
    }

    private static Map<String, Object> auditDetail(OrderConnector connector) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("orderConnectorId", connector.id().toString());
        detail.put("connectorType", connector.type().name());
        detail.put("name", connector.name());
        detail.put("enabled", String.valueOf(connector.enabled()));
        return detail;
    }

    static String credentialName(OrderConnectorType type, String name) {
        String label = switch (type) {
            case SHOPIFY -> "Shopify";
            case WOOCOMMERCE -> "WooCommerce";
            case ODOO -> "Odoo";
        };
        String full = "Conector " + label + ": " + name;
        return full.length() <= 120 ? full : full.substring(0, 120);
    }

    /** "Paid, partially_paid " -> "paid,partially_paid"; refuses what the column would. */
    static String statuses(String csv) {
        String normalised = OrderConnector.split(csv).stream().collect(Collectors.joining(","));
        if (!normalised.matches("[a-z0-9_,-]*")) {
            throw new InvalidRequestException("Los estados son valores de la plataforma separados por comas "
                    + "(letras, números, '_' y '-').");
        }
        return normalised;
    }

    private static OrderConnectorType parseType(String type) {
        try {
            return OrderConnectorType.valueOf(required(type, "type").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            throw new InvalidRequestException("type debe ser SHOPIFY, WOOCOMMERCE u ODOO.");
        }
    }

    private static ConnectorEventStatus parseStatus(String status) {
        try {
            return ConnectorEventStatus.valueOf(status.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            throw new InvalidRequestException("status no es un estado de evento.");
        }
    }

    private static String required(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new InvalidRequestException(field + " es obligatorio.");
        }
        return value.strip();
    }
}
