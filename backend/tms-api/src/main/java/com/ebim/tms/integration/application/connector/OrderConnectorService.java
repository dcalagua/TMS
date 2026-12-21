package com.ebim.tms.integration.application.connector;

import com.ebim.tms.integration.application.IntegrationClientRequest;
import com.ebim.tms.integration.application.IntegrationClientSecretView;
import com.ebim.tms.integration.application.IntegrationClientService;
import com.ebim.tms.integration.application.WebhookSecretVault;
import com.ebim.tms.integration.application.WebhookTargetPolicy;
import com.ebim.tms.integration.application.port.OdooGateway;
import com.ebim.tms.integration.application.port.OrderConnectorEventStorePort;
import com.ebim.tms.integration.application.port.OrderConnectorStorePort;
import com.ebim.tms.integration.application.port.TiendanubeGateway;
import com.ebim.tms.integration.domain.IntegrationScope;
import com.ebim.tms.integration.domain.connector.ConnectorEventStatus;
import com.ebim.tms.integration.domain.connector.OrderConnector;
import com.ebim.tms.integration.domain.connector.OrderConnectorEvent;
import com.ebim.tms.integration.domain.connector.OrderConnectorType;
import com.ebim.tms.integration.domain.connector.SapB1Document;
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
    /** The event log is read newest first. */
    private static final List<PageQuery.SortTerm> EVENTS_ORDER = List.of(new PageQuery.SortTerm("receivedAt", true));

    private final OrderConnectorStorePort connectors;
    private final OrderConnectorEventStorePort events;
    private final IntegrationClientService clientService;
    private final OriginLookupPort origins;
    private final WebhookSecretVault vault;
    private final WebhookTargetPolicy targetPolicy;
    private final OrderConnectorRuntime runtime;
    private final OrderConnectorIntakeService intake;
    private final OdooPollService polls;
    private final OdooGateway odoo;
    private final SapB1PollService sapb1Polls;
    private final TiendanubeGateway tiendanube;
    private final AuditActorProvider actors;
    private final AuditRecorder audit;
    private final ObjectMapper json;
    private final String publicApiBaseUrl;
    private final boolean sapb1AllowPrivateNetwork;

    public OrderConnectorService(OrderConnectorStorePort connectors, OrderConnectorEventStorePort events,
            IntegrationClientService clientService, OriginLookupPort origins, WebhookSecretVault vault,
            WebhookTargetPolicy targetPolicy, OrderConnectorRuntime runtime, OrderConnectorIntakeService intake,
            OdooPollService polls, OdooGateway odoo, SapB1PollService sapb1Polls, TiendanubeGateway tiendanube,
            AuditActorProvider actors, AuditRecorder audit, ObjectMapper json,
            @Value("${tms.connectors.public-api-base-url:}") String publicApiBaseUrl,
            @Value("${tms.connectors.sapb1.allow-private-network:false}") boolean sapb1AllowPrivateNetwork) {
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
        this.sapb1Polls = sapb1Polls;
        this.tiendanube = tiendanube;
        this.actors = actors;
        this.audit = audit;
        this.json = json;
        this.publicApiBaseUrl = publicApiBaseUrl;
        this.sapb1AllowPrivateNetwork = sapb1AllowPrivateNetwork;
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
                        + "conector se autentica con la firma de la tienda o la clave del ERP. Revocarla detiene el conector.",
                CONNECTOR_SCOPES, null));

        String externalSource = type.sourcePrefix() + "-"
                + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
        OrderConnector connector = new OrderConnector(scope.companyId(), type, name, externalSource,
                credential.client().id(), originId, actor);
        apply(connector, request, type, name, originId, actor);
        replaceSecretIfGiven(connector, request.secret(), actor);
        replaceApiTokenIfGiven(connector, request.apiToken(), actor);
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
        String previousSapB1Url = connector.sapb1BaseUrl();
        String previousSapB1Pin = connector.sapb1TlsSha256();
        boolean hadSecret = connector.hasSecret();
        apply(connector, request, connector.type(), name, originId, actor);
        boolean newSecret = request.secret() != null && !request.secret().isBlank();
        // Security review 2026-11-30, NS-07: the API key is write-only, but the next test or poll sends it to
        // whatever URL the connector names; pointing it at another server therefore takes the key again.
        if (connector.type() == OrderConnectorType.ODOO && hadSecret
                && !Objects.equals(previousOdooUrl, connector.odooBaseUrl()) && !newSecret) {
            throw new InvalidRequestException("Cambiar la URL de Odoo exige volver a ingresar la clave de API.");
        }
        // The same for SAP B1 (V92), and for its pinned certificate: trusting another certificate is trusting
        // another server with the password.
        if (connector.type() == OrderConnectorType.SAP_B1 && hadSecret && !newSecret
                && (!Objects.equals(previousSapB1Url, connector.sapb1BaseUrl())
                        || !Objects.equals(previousSapB1Pin, connector.sapb1TlsSha256()))) {
            throw new InvalidRequestException(
                    "Cambiar la URL o el certificado de SAP Business One exige volver a ingresar la contraseña.");
        }
        replaceSecretIfGiven(connector, request.secret(), actor);
        replaceApiTokenIfGiven(connector, request.apiToken(), actor);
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

    /**
     * "Probar conexión": logs in to Odoo or SAP B1 and counts what would be read; checks a Tiendanube token and
     * the webhooks registered on the store; for the other shops, reports the last delivery.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ConnectionTestView test(CompanyScope scope, UUID id) {
        OrderConnector connector = connectors.findByIdAndCompanyId(id, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Order connector not found."));
        if (!connector.hasSecret()) {
            return new ConnectionTestView(false, "Falta la clave del conector.", null);
        }
        if (connector.type() == OrderConnectorType.SAP_B1) {
            return sapb1Polls.test(connector);
        }
        if (connector.type() == OrderConnectorType.TIENDANUBE) {
            return testTiendanube(connector);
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

    /**
     * Tiendanube: the token reads the store's webhooks (so it is valid and has access), and the answer says which
     * of the order events point at this connector.
     */
    private ConnectionTestView testTiendanube(OrderConnector connector) {
        if (!connector.hasApiToken()) {
            return new ConnectionTestView(false, "Falta el token de acceso de Tiendanube.", null);
        }
        try {
            List<tools.jackson.databind.JsonNode> hooks = tiendanube.webhooks(connector.tiendanubeStoreId(),
                    vault.open(connector.apiTokenCiphertext()));
            String path = "/integration/v1/connectors/" + connector.id() + "/tiendanube";
            Set<String> registered = new java.util.TreeSet<>();
            for (tools.jackson.databind.JsonNode hook : hooks) {
                String url = ConnectorJson.text(hook, "url");
                String event = ConnectorJson.text(hook, "event");
                if (url != null && event != null && url.endsWith(path)) {
                    registered.add(event);
                }
            }
            Set<String> missing = new java.util.TreeSet<>(Set.of(TiendanubeOrderMapper.TOPIC_CREATED,
                    TiendanubeOrderMapper.TOPIC_UPDATED, TiendanubeOrderMapper.TOPIC_CANCELLED));
            missing.removeAll(registered);
            return missing.isEmpty()
                    ? new ConnectionTestView(true, "Token válido; webhooks registrados: " + String.join(", ", registered)
                            + ".", null)
                    : new ConnectionTestView(false, "Token válido, pero faltan webhooks hacia este conector: "
                            + String.join(", ", missing) + ".", null);
        } catch (TiendanubeGateway.TiendanubeException failed) {
            return new ConnectionTestView(false, failed.getMessage(), null);
        }
    }

    /** "Sincronizar ahora" (Odoo, SAP Business One): one poll, now, as the connector's credential. */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ConnectorPollResult syncNow(CompanyScope scope, UUID id) {
        OrderConnectorRuntime.Bound bound = bind(scope, id);
        if (bound.connector().type().isWebhook()) {
            throw new InvalidRequestException(
                    "Solo un conector de Odoo o SAP Business One se sincroniza desde TMS; las tiendas envían webhooks.");
        }
        if (!bound.connector().enabled()) {
            throw new ConflictException("Activa el conector antes de sincronizarlo.");
        }
        return bound.connector().type() == OrderConnectorType.SAP_B1 ? sapb1Polls.pollNow(bound) : polls.pollNow(bound);
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderConnectorEventView> events(CompanyScope scope, UUID connectorId, String status,
            PageQuery pageQuery) {
        find(scope, connectorId);
        PageResponse<OrderConnectorEvent> found = events.findPage(scope.companyId(), connectorId,
                status == null || status.isBlank() ? null : parseStatus(status), EVENTS_ORDER,
                pageQuery.pageNumber(), pageQuery.pageSize());
        return new PageResponse<>(found.content().stream().map(OrderConnectorEventView::of).toList(),
                pageQuery.pageNumber(), pageQuery.pageSize(), found.totalElements());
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
                case SHOPIFY, WOOCOMMERCE, JUMPSELLER, TIENDANUBE -> CommerceWebhookService.map(
                        bound.connector().type(), event.topic(), json.readTree(event.payload()));
                case ODOO -> OdooPickingMapper.map(json.readTree(event.payload()), bound.scope().zoneId());
                case SAP_B1 -> SapB1DocumentMapper.map(json.readTree(event.payload()), bound.scope().zoneId());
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
        return List.of(new OrderSourceView(connector.id(), connector.name(), connector.type(),
                event.get().externalId(), event.get().externalNumber(), event.get().status(),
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
        if (type == OrderConnectorType.TIENDANUBE) {
            String storeId = required(request.storeId(), "storeId");
            if (!storeId.matches("[0-9]{1,20}")) {
                throw new InvalidRequestException("storeId es el número de la tienda en Tiendanube (solo dígitos).");
            }
            connector.configureTiendanube(storeId, actor);
        }
        if (type == OrderConnectorType.SAP_B1) {
            String url = required(request.sapb1BaseUrl(), "sapb1BaseUrl");
            try {
                url = targetPolicy.requireAllowed(url, sapb1AllowPrivateNetwork);
            } catch (InvalidRequestException refused) {
                throw new InvalidRequestException(refused.getMessage().replace("targetUrl", "sapb1BaseUrl")
                        + (sapb1AllowPrivateNetwork ? "" : " Si SAP B1 está en una red privada, el equipo de despliegue "
                                + "debe habilitar TMS_CONNECTORS_SAPB1_ALLOW_PRIVATE_NETWORK y una VPN."));
            }
            SapB1Document document = sapb1Document(request.sapb1Document());
            String field = request.sapb1WriteBackField() == null || request.sapb1WriteBackField().isBlank() ? null
                    : request.sapb1WriteBackField().strip();
            if (field != null && !field.matches("U_[A-Za-z0-9_]{1,50}")) {
                throw new InvalidRequestException(
                        "sapb1WriteBackField es un campo de usuario de SAP B1 (U_...); vacío escribe en Comentarios.");
            }
            connector.configureSapB1(url, required(request.sapb1CompanyDb(), "sapb1CompanyDb"),
                    required(request.sapb1Username(), "sapb1Username"), document,
                    Boolean.TRUE.equals(request.sapb1WriteBack()), field, fingerprint(request.sapb1TlsSha256()), actor);
        }
    }

    /** Blank is the default, the sales orders. */
    private static SapB1Document sapb1Document(String requested) {
        if (requested == null || requested.isBlank()) {
            return SapB1Document.ORDERS;
        }
        try {
            return SapB1Document.valueOf(requested.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            throw new InvalidRequestException("sapb1Document debe ser ORDERS o DELIVERY_NOTES.");
        }
    }

    /** "AB:CD:..." or "abcd..." -> 64 lower-case hex characters; blank -> null (the JDK trust store). */
    static String fingerprint(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String hex = value.replaceAll("[\\s:]", "").toLowerCase(Locale.ROOT);
        if (!hex.matches("[0-9a-f]{64}")) {
            throw new InvalidRequestException(
                    "sapb1TlsSha256 es la huella SHA-256 del certificado: 64 caracteres hexadecimales (con o sin ':').");
        }
        return hex;
    }

    private void replaceApiTokenIfGiven(OrderConnector connector, String token, UUID actor) {
        if (token == null || token.isBlank()) {
            return;
        }
        if (connector.type() != OrderConnectorType.TIENDANUBE) {
            throw new InvalidRequestException("apiToken solo aplica a un conector de Tiendanube.");
        }
        String value = token.strip();
        if (value.length() < MIN_SECRET_LENGTH) {
            throw new InvalidRequestException("El token debe tener al menos " + MIN_SECRET_LENGTH + " caracteres.");
        }
        WebhookSecretVault.SealedSecret sealed = vault.sealWithHint(value);
        connector.replaceApiToken(sealed.ciphertext(), sealed.algorithm(), sealed.hint(), actor);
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
        if (!connector.hasCredentials()) {
            throw new ConflictException("Guarda el token de acceso de Tiendanube antes de activar el conector.");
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
        String full = "Conector " + type.label() + ": " + name;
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
            throw new InvalidRequestException(
                    "type debe ser SHOPIFY, WOOCOMMERCE, JUMPSELLER, TIENDANUBE, ODOO o SAP_B1.");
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
