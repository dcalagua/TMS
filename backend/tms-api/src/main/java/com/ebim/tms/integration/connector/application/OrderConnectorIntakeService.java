package com.ebim.tms.integration.connector.application;

import com.ebim.tms.integration.connector.domain.ConnectorEventStatus;
import com.ebim.tms.integration.connector.domain.OrderConnector;
import com.ebim.tms.integration.connector.domain.OrderConnectorEvent;
import com.ebim.tms.integration.connector.infrastructure.OrderConnectorEventRepository;
import com.ebim.tms.integration.connector.infrastructure.OrderConnectorRepository;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.geocoding.GeocodeQuery;
import com.ebim.tms.shared.geocoding.GeocodeResult;
import com.ebim.tms.shared.geocoding.GeocodingPort;
import com.ebim.tms.shared.reference.DestinationLookupPort;
import com.ebim.tms.shared.reference.LocationIntakeCommand;
import com.ebim.tms.shared.reference.LocationIntakePort;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.OrderHoldPort;
import com.ebim.tms.shared.reference.OrderIntakeCommand;
import com.ebim.tms.shared.reference.OrderIntakePort;
import com.ebim.tms.shared.reference.OrderIntakeResult;
import com.ebim.tms.shared.reference.OrderNotificationContactPort;
import com.ebim.tms.shared.reference.OriginLookupPort;
import com.ebim.tms.shared.security.CompanyScope;
import jakarta.validation.ConstraintViolationException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Where an order from Shopify, WooCommerce or Odoo becomes a TMS order (ADR-038). Every connector,
 * pushed or pulled, ends here, and here only the existing doors are used:
 *
 * <ul>
 *   <li>the destination through {@link LocationIntakePort} - the same upsert as
 *       {@code POST /integration/v1/locations}, matched first by its code;</li>
 *   <li>the order through {@link OrderIntakePort} - the same upsert as {@code POST /integration/v1/orders},
 *       keyed on {@code (connector external source, platform id)}, so an order already planned or
 *       cancelled in TMS is refused exactly as it would be for a partner;</li>
 *   <li>a cancellation through {@link OrderHoldPort#placeFromIntegration}: a blocking hold a planner
 *       lifts or acts on, never a cancel (ADR-025 D-03);</li>
 *   <li>the consignee's phone through {@link OrderNotificationContactPort}, fill-only.</li>
 * </ul>
 *
 * <p>No {@code @Transactional} here, deliberately, for the reason {@code IntegrationOrderService} gives:
 * each port call is its own transaction, so a refusal of the order (a conflict, a validation error)
 * rolls back that write alone and is still recorded on the event as what happened. The caller has bound
 * the connector's company and credential to the thread, so every statement runs as {@code tms_app}
 * under RLS and is attributed to the connector's integration credential.
 */
@Service
public class OrderConnectorIntakeService {

    private static final Logger log = LoggerFactory.getLogger(OrderConnectorIntakeService.class);

    /** The statuses that mean "this platform state was applied to the order". */
    static final Set<ConnectorEventStatus> APPLIED =
            EnumSet.of(ConnectorEventStatus.CREATED, ConnectorEventStatus.UPDATED, ConnectorEventStatus.UNCHANGED);

    private static final int MAX_MATERIAL_CODE = 64;
    private static final int MAX_DESCRIPTION = 200;
    private static final int MAX_UOM = 16;

    private final OrderConnectorEventRepository events;
    private final OrderConnectorRepository connectors;
    private final OrderIntakePort orderIntake;
    private final LocationIntakePort locationIntake;
    private final DestinationLookupPort destinations;
    private final OriginLookupPort origins;
    private final OrderHoldPort holds;
    private final OrderNotificationContactPort contacts;
    private final ObjectProvider<GeocodingPort> geocoding;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public OrderConnectorIntakeService(OrderConnectorEventRepository events, OrderConnectorRepository connectors,
            OrderIntakePort orderIntake, LocationIntakePort locationIntake, DestinationLookupPort destinations,
            OriginLookupPort origins, OrderHoldPort holds, OrderNotificationContactPort contacts,
            ObjectProvider<GeocodingPort> geocoding, PlatformTransactionManager transactionManager, Clock clock) {
        this.events = events;
        this.connectors = connectors;
        this.orderIntake = orderIntake;
        this.locationIntake = locationIntake;
        this.destinations = destinations;
        this.origins = origins;
        this.holds = holds;
        this.contacts = contacts;
        this.geocoding = geocoding;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /**
     * Stores a delivery before anything is done with it, so a crash mid-way leaves a {@code RECEIVED}
     * row to retry rather than nothing.
     *
     * @return the new event, or empty when this exact delivery - same connector, topic, external id and
     *     payload bytes - was received before: a platform retry or a replayed capture, which is
     *     acknowledged and not applied twice
     */
    public Optional<OrderConnectorEvent> record(OrderConnector connector, String topic, String externalId,
            String externalNumber, String payload, OffsetDateTime sourceUpdatedAt) {
        String hash = sha256(payload);
        try {
            return transactions.execute(status -> {
                if (events.existsByCompanyIdAndConnectorIdAndTopicAndExternalIdAndPayloadHash(connector.companyId(),
                        connector.id(), topic, externalId, hash)) {
                    return Optional.<OrderConnectorEvent>empty();
                }
                OffsetDateTime now = OffsetDateTime.now(clock);
                OrderConnectorEvent saved = events.saveAndFlush(new OrderConnectorEvent(connector.companyId(),
                        connector.id(), truncate(topic, 60), truncate(externalId, 128), truncate(externalNumber, 128),
                        hash, payload, sourceUpdatedAt, now));
                connectors.touchLastEvent(connector.id(), connector.companyId(), now);
                return Optional.of(saved);
            });
        } catch (DataIntegrityViolationException raced) {
            if (String.valueOf(raced.getMostSpecificCause().getMessage()).contains("uq_order_connector_event_delivery")) {
                return Optional.empty(); // the same delivery, landed first on another connection
            }
            throw raced;
        }
    }

    /**
     * Applies one mapped order and records the outcome on its event. Never throws for a business
     * refusal: that is a {@code FAILED} or {@code SKIPPED} event with the reason, visible on the
     * connector's log and retryable from there.
     */
    public OrderConnectorEvent process(OrderConnector connector, UUID eventId, ConnectorOrder order, CompanyScope scope,
            UUID integrationClientId) {
        Decision decision;
        try {
            decision = decide(connector, eventId, order, scope, integrationClientId);
        } catch (RuntimeException failure) {
            decision = Decision.failed(describe(failure, connector, eventId));
        }
        return finish(scope, eventId, decision);
    }

    /** Records a failure that happened before mapping (an unreadable payload) on the event. */
    public OrderConnectorEvent fail(CompanyScope scope, UUID eventId, String reason) {
        return finish(scope, eventId, Decision.failed(reason));
    }

    private Decision decide(OrderConnector connector, UUID eventId, ConnectorOrder order, CompanyScope scope,
            UUID integrationClientId) {
        String status = order.status() == null ? null : order.status().toLowerCase(Locale.ROOT);

        if (order.cancelled() || (status != null && connector.cancelStatusSet().contains(status))) {
            return hold(connector, order, scope, integrationClientId);
        }
        Set<String> accepted = connector.acceptStatusSet();
        if (!accepted.isEmpty() && (status == null || !accepted.contains(status))) {
            return Decision.skipped("El estado «" + (status == null ? "sin estado" : status)
                    + "» no está entre los que crean pedidos (" + String.join(", ", accepted) + ").");
        }
        if (order.updatedAt() != null) {
            Optional<OffsetDateTime> newest = events.latestAppliedSourceUpdate(scope.companyId(), connector.id(),
                    order.externalId(), APPLIED);
            if (newest.isPresent() && order.updatedAt().isBefore(newest.get())) {
                return Decision.skipped("Entrega desactualizada: ya se aplicó una versión más reciente del pedido ("
                        + newest.get() + ").");
            }
        }

        String originCode = origins.findActiveInCompany(connector.originId(), scope.companyId())
                .map(MasterReference::code)
                .orElseThrow(() -> new InvalidRequestException(
                        "El origen configurado en el conector ya no está activo. Elige otro en el conector."));
        String destinationCode = resolveDestination(connector, order, scope);

        OrderIntakeCommand command = new OrderIntakeCommand(
                connector.externalSource(),
                truncate(order.externalId(), 128),
                originCode,
                destinationCode,
                truncate(order.customerName(), 200),
                truncate(order.externalNumber(), 100),
                serviceDate(connector, order, scope),
                connector.defaultPriority(),
                null,
                null,
                // A declared total only for an order without lines: with lines, OrderTotals derives the figure and
                // a platform total that disagrees by a rounding (or a line dropped as not shippable) is refused.
                order.lines().isEmpty() ? order.totalWeightKg() : null,
                null,
                null,
                lines(order),
                connector.markReadyForPlanning());

        OrderIntakeResult result;
        try {
            result = orderIntake.upsert(scope, command);
        } catch (ConflictException alreadyPlanned) {
            // The order exists and a planner has it (PLANNED, on a trip, CANCELLED): an integration may not
            // rewrite it. Not a failure to retry - the change is recorded for a person to act on.
            return Decision.skipped("No se aplicó el cambio: " + alreadyPlanned.getMessage());
        }

        try {
            contacts.recordConsigneePhoneIfAbsent(scope, result.id(), order.phone());
        } catch (RuntimeException contactFailure) {
            // The phone is a convenience for notices; the order is what matters and it is saved.
            log.warn("Order connector {} could not record the consignee phone of order {}", connector.id(),
                    result.id(), contactFailure);
        }

        String detail = result.releaseRefusedBy().isEmpty() ? null
                : "Quedó sin liberar para planificar: " + String.join(", ", result.releaseRefusedBy()) + ".";
        ConnectorEventStatus outcome = switch (result.outcome()) {
            case CREATED -> ConnectorEventStatus.CREATED;
            case UPDATED -> ConnectorEventStatus.UPDATED;
            case UNCHANGED -> ConnectorEventStatus.UNCHANGED;
        };
        return new Decision(outcome, detail, result.id(), result.orderNumber());
    }

    /** ADR-025 D-03: a cancellation on the platform is a hold in TMS, which a person decides on. */
    private Decision hold(OrderConnector connector, ConnectorOrder order, CompanyScope scope, UUID integrationClientId) {
        String platform = switch (connector.type()) {
            case SHOPIFY -> "Shopify";
            case WOOCOMMERCE -> "WooCommerce";
            case ODOO -> "Odoo";
        };
        String reason = "Cancelado en " + platform + " (" + connector.name() + ", pedido "
                + (order.externalNumber() == null ? order.externalId() : order.externalNumber())
                + "). Revisa si debe anularse o seguir.";
        OrderHoldPort.IntegrationHoldCommand command = new OrderHoldPort.IntegrationHoldCommand(integrationClientId,
                connector.externalSource(), truncate(order.externalId(), 128), connector.type().name() + "_CANCELLED",
                truncate(reason, 500), true);
        OrderHoldPort.IntegrationHoldResult result = transactions.execute(
                status -> holds.placeFromIntegration(scope, command));
        return switch (result.outcome()) {
            case PLACED -> new Decision(ConnectorEventStatus.HELD,
                    "Pedido retenido: la cancelación espera la decisión de un planificador.", result.orderId(),
                    result.orderNumber());
            case ALREADY_HELD -> new Decision(ConnectorEventStatus.HELD, "El pedido ya estaba retenido por esta cancelación.",
                    result.orderId(), result.orderNumber());
            case ORDER_CLOSED -> new Decision(ConnectorEventStatus.SKIPPED,
                    "El pedido ya está entregado o anulado en TMS: no hay nada que retener.", result.orderId(),
                    result.orderNumber());
            case UNKNOWN_ORDER -> Decision.skipped("TMS no recibió este pedido: no hay nada que retener.");
        };
    }

    /**
     * The destination of a shop order: matched by a code derived from the recipient and the address, and
     * created through the location intake the first time it appears. An address that changes is another
     * destination (the old one is left as it was); a destination a person later geocoded or corrected is
     * found by its code and not touched again.
     */
    String resolveDestination(OrderConnector connector, ConnectorOrder order, CompanyScope scope) {
        ConnectorOrder.Address address = order.shipTo();
        if (address == null || address.isEmpty()) {
            throw new InvalidRequestException("El pedido no trae dirección de entrega.");
        }
        String country = address.countryCode() != null ? address.countryCode().strip().toUpperCase(Locale.ROOT)
                : connector.defaultCountry();
        if (country == null || country.isBlank()) {
            throw new InvalidRequestException(
                    "La dirección no trae país y el conector no tiene país por defecto.");
        }
        String name = firstText(address.name(), order.customerName(), "Cliente " + order.externalNumber());
        String key = sha256(String.join("|", lower(name), lower(address.address1()), lower(address.address2()),
                lower(address.city()), lower(address.province()), lower(address.zip()), country.toLowerCase(Locale.ROOT)));
        String code = connector.type().destinationPrefix() + "-" + key.substring(0, 12).toUpperCase(Locale.ROOT);

        if (!destinations.findActiveByCodesInCompany(Set.of(code), scope.companyId()).isEmpty()) {
            return code;
        }

        BigDecimal latitude = address.latitude();
        BigDecimal longitude = address.longitude();
        if ((latitude == null || longitude == null) && connector.geocodeDestinations()) {
            BigDecimal[] point = geocode(address, country);
            if (point != null) {
                latitude = point[0];
                longitude = point[1];
            }
        }
        if (latitude == null || longitude == null) {
            latitude = null;
            longitude = null;
        }

        String street = ConnectorJson.joined(", ", address.address1(), address.address2());
        LocationIntakeCommand command = new LocationIntakeCommand(
                code,
                truncate(name + (address.city() == null ? "" : " - " + address.city()), 200),
                "CUSTOMER",
                Set.of("DESTINATION"),
                truncate(street, 500),
                address.zip() == null ? null : truncate("CP " + address.zip(), 300),
                null,
                truncate(address.city(), 120),
                truncate(address.province(), 120),
                country,
                scope.timeZone() == null || scope.timeZone().isBlank() ? "UTC" : scope.timeZone(),
                latitude,
                longitude,
                null,
                0,
                truncate(connector.externalSource(), 60),
                key,
                null);
        locationIntake.upsert(scope, command);
        return code;
    }

    private BigDecimal[] geocode(ConnectorOrder.Address address, String country) {
        GeocodingPort port = geocoding.getIfAvailable();
        if (port == null || !port.isAvailable()) {
            return null;
        }
        try {
            GeocodeResult result = port.geocode(new GeocodeQuery(ConnectorJson.joined(" ", address.address1(),
                    address.address2()), null, address.city(), address.province(), country), 1);
            if (result.status() == GeocodeResult.Status.FOUND) {
                return new BigDecimal[] {result.candidates().get(0).latitude(), result.candidates().get(0).longitude()};
            }
        } catch (RuntimeException unavailable) {
            log.debug("Geocoding a connector destination failed; it is created without coordinates", unavailable);
        }
        return null;
    }

    /** The order's own delivery date, else its order date in the company's zone plus the connector's offset. */
    static LocalDate serviceDate(OrderConnector connector, ConnectorOrder order, CompanyScope scope) {
        if (order.requestedDate() != null) {
            return order.requestedDate();
        }
        LocalDate ordered = order.createdAt() == null ? scope.today()
                : order.createdAt().atZoneSameInstant(scope.zoneId()).toLocalDate();
        return ordered.plusDays(connector.serviceDateOffsetDays());
    }

    private static List<OrderIntakeCommand.Line> lines(ConnectorOrder order) {
        return order.lines().stream()
                .map(line -> new OrderIntakeCommand.Line(
                        truncate(line.sku(), MAX_MATERIAL_CODE),
                        truncate(firstText(line.description(), line.sku()), MAX_DESCRIPTION),
                        line.quantity(),
                        truncate(line.uom() == null ? "UN" : line.uom(), MAX_UOM),
                        line.unitWeightKg(),
                        line.unitVolumeM3(),
                        null))
                .toList();
    }

    private OrderConnectorEvent finish(CompanyScope scope, UUID eventId, Decision decision) {
        return transactions.execute(status -> {
            OrderConnectorEvent event = events.findByIdAndCompanyId(eventId, scope.companyId())
                    .orElseThrow(() -> new ResourceNotFoundException("Connector event not found."));
            event.finish(decision.status(), decision.detail(), decision.orderId(), decision.orderNumber(),
                    OffsetDateTime.now(clock));
            return events.saveAndFlush(event);
        });
    }

    /** What a person reads on a FAILED event: the rule that refused it, never a stack trace. */
    private static String describe(RuntimeException failure, OrderConnector connector, UUID eventId) {
        if (failure instanceof ConstraintViolationException violations) {
            return violations.getConstraintViolations().stream()
                    .map(violation -> violation.getPropertyPath() + ": " + violation.getMessage())
                    .sorted()
                    .collect(Collectors.joining("; "));
        }
        if (failure instanceof InvalidRequestException || failure instanceof ResourceNotFoundException
                || failure instanceof ConflictException) {
            return failure.getMessage();
        }
        log.error("Order connector {} failed on event {} unexpectedly", connector.id(), eventId, failure);
        return "Error inesperado al procesar el evento. Reintenta; si se repite, revisa los registros del servidor.";
    }

    static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((value == null ? "" : value).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is not available", impossible);
        }
    }

    private static String lower(String value) {
        return value == null ? "" : value.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private static String firstText(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.strip();
            }
        }
        return null;
    }

    static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

    /** What processing decided, before it is written on the event. */
    record Decision(ConnectorEventStatus status, String detail, UUID orderId, String orderNumber) {

        static Decision skipped(String detail) {
            return new Decision(ConnectorEventStatus.SKIPPED, detail, null, null);
        }

        static Decision failed(String detail) {
            return new Decision(ConnectorEventStatus.FAILED, detail, null, null);
        }
    }
}
