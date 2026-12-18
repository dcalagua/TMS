package com.ebim.tms.integration.application.connector;

import com.ebim.tms.integration.application.WebhookSecretVault;
import com.ebim.tms.integration.application.port.OrderConnectorDirectoryPort;
import com.ebim.tms.integration.application.port.TiendanubeGateway;
import com.ebim.tms.integration.domain.connector.ConnectorEventStatus;
import com.ebim.tms.integration.domain.connector.OrderConnector;
import com.ebim.tms.integration.domain.connector.OrderConnectorEvent;
import com.ebim.tms.integration.domain.connector.OrderConnectorType;
import com.ebim.tms.integration.domain.connector.WebhookSignature;
import com.ebim.tms.shared.api.InvalidRequestException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Receives a Shopify, WooCommerce, Jumpseller or Tiendanube webhook for one connector (ADR-038, V87/V92).
 *
 * <h2>Order of the checks, and why</h2>
 *
 * <ol>
 *   <li><b>Which connector</b> - the id in the URL, resolved on the owner connection
 *       ({@link OrderConnectorDirectoryPort}). Unknown, of another type, or whose company or credential is
 *       inactive: {@code 404}, all alike.</li>
 *   <li><b>Is it really the shop</b> - the HMAC-SHA256 of the raw body under the connector's secret against
 *       the header, before anything else is read or written. A wrong or missing signature is {@code 401} and
 *       leaves no trace but a log line: a caller who does not hold the secret does not get to fill the event
 *       log.</li>
 *   <li><b>May this tenant write</b> - suspension (ADR-021, {@code 423}) and commercial access (ADR-017),
 *       exactly as the partner chain applies them, and the connector's own switch ({@code 409} while it is
 *       disabled, so the platform keeps retrying and nothing is lost while it is off).</li>
 *   <li><b>Tiendanube only: is it this store, and what is the order</b> - its webhook carries ids only and its
 *       app secret signs for every store that installed the app, so the body's {@code store_id} must be the
 *       connector's, and the order is then read from the REST API ({@link TiendanubeGateway}). An API that
 *       cannot be reached is {@code 503} with nothing stored: Tiendanube retries the webhook.</li>
 *   <li><b>Is it new</b> - the event row is keyed on (connector, topic, external id, payload hash): a
 *       platform retry or a replayed capture is {@code 200 DUPLICATE} and applies nothing.</li>
 *   <li><b>Apply</b> - {@link OrderConnectorIntakeService}, as the connector's credential.</li>
 * </ol>
 *
 * <p>A delivery that was stored is answered {@code 200} whatever its business outcome: a {@code FAILED}
 * event is retried from TMS, where the reason is visible, not by the shop hammering the same refusal.
 */
@Service
public class CommerceWebhookService {

    private static final Logger log = LoggerFactory.getLogger(CommerceWebhookService.class);

    private final OrderConnectorDirectoryPort directory;
    private final OrderConnectorRuntime runtime;
    private final OrderConnectorIntakeService intake;
    private final WebhookSecretVault vault;
    private final TiendanubeGateway tiendanube;
    private final ObjectMapper json;

    public CommerceWebhookService(OrderConnectorDirectoryPort directory, OrderConnectorRuntime runtime,
            OrderConnectorIntakeService intake, WebhookSecretVault vault, TiendanubeGateway tiendanube,
            ObjectMapper json) {
        this.directory = directory;
        this.runtime = runtime;
        this.intake = intake;
        this.vault = vault;
        this.tiendanube = tiendanube;
        this.json = json;
    }

    /** What the webhook controller answers. */
    public record Receipt(int httpStatus, String result, UUID eventId, String orderNumber, String detail) {

        static Receipt of(int httpStatus, String result, String detail) {
            return new Receipt(httpStatus, result, null, null, detail);
        }
    }

    /**
     * @param topic     the platform's event header ({@code X-Shopify-Topic}, {@code X-WC-Webhook-Topic},
     *                  {@code Jumpseller-Event}); null for Tiendanube, whose event is in the body
     * @param signature the platform's signature header
     * @param body      the raw bytes, exactly as received
     */
    public Receipt receive(UUID connectorId, OrderConnectorType type, String topic, String signature, byte[] body) {
        if (!type.isWebhook()) {
            return Receipt.of(404, "NOT_FOUND", "Not found.");
        }
        Optional<OrderConnectorDirectoryPort.ResolvedConnector> resolved = directory.resolve(connectorId)
                .filter(found -> found.type() == type);
        if (resolved.isEmpty()) {
            return Receipt.of(404, "NOT_FOUND", "Not found.");
        }
        Optional<OrderConnectorRuntime.Bound> bound = runtime.bind(connectorId, resolved.get().companyId());
        if (bound.isEmpty() || !bound.get().connector().hasSecret()) {
            return Receipt.of(404, "NOT_FOUND", "Not found.");
        }
        OrderConnector connector = bound.get().connector();

        byte[] raw = body == null ? new byte[0] : body;
        if (type == OrderConnectorType.WOOCOMMERCE && isWooPing(topic, raw)) {
            // WooCommerce pings a new webhook with "webhook_id=<n>" and activates it only on a 2xx.
            return Receipt.of(200, "PING", null);
        }
        String secret = vault.open(connector.secretCiphertext());
        boolean verified = type == OrderConnectorType.TIENDANUBE
                ? WebhookSignature.verifiesHexOrBase64(raw, secret, signature)
                : WebhookSignature.verifies(raw, secret, signature);
        if (!verified) {
            log.warn("Order connector {} ({}) refused a webhook: signature missing or wrong", connectorId, type);
            return Receipt.of(401, "INVALID_SIGNATURE", "The webhook signature does not verify.");
        }

        runtime.requireOperational(bound.get().scope());
        if (!connector.enabled()) {
            return Receipt.of(409, "DISABLED", "This connector is switched off in TMS; the delivery was not stored.");
        }

        JsonNode document;
        try {
            document = json.readTree(raw);
        } catch (JacksonException unreadable) {
            return Receipt.of(400, "INVALID_PAYLOAD", "The body is not an order this connector can read.");
        }
        String normalisedTopic = normaliseTopic(type, topic, document);
        if (!topicsOf(type).contains(normalisedTopic)) {
            return Receipt.of(200, "IGNORED", "Topic '" + normalisedTopic + "' is not one this connector acts on.");
        }

        byte[] payloadBytes = raw;
        if (type == OrderConnectorType.TIENDANUBE) {
            String storeId = ConnectorJson.text(document, "store_id");
            if (storeId == null || !storeId.equals(connector.tiendanubeStoreId())) {
                // The app secret is the app's, not the store's: another store's webhook verifies too.
                log.warn("Tiendanube connector {} received a webhook for another store; ignored", connectorId);
                return Receipt.of(200, "IGNORED", "The webhook is for another Tiendanube store.");
            }
            String orderId = ConnectorJson.text(document, "id");
            if (orderId == null) {
                return Receipt.of(400, "INVALID_PAYLOAD", "The body is not an order this connector can read.");
            }
            Optional<JsonNode> order;
            try {
                order = tiendanube.order(storeId, orderId, vault.open(connector.apiTokenCiphertext()));
            } catch (TiendanubeGateway.TiendanubeException unavailable) {
                log.warn("Tiendanube connector {} could not read order {}: {}", connectorId, orderId,
                        unavailable.getMessage());
                return Receipt.of(503, "UPSTREAM_UNAVAILABLE",
                        "The order could not be read from Tiendanube; nothing was stored. Retry later.");
            }
            if (order.isPresent()) {
                document = order.get();
                payloadBytes = json.writeValueAsBytes(document);
            } else if (!TiendanubeOrderMapper.TOPIC_CANCELLED.equals(normalisedTopic)) {
                return Receipt.of(200, "IGNORED", "Tiendanube no longer has this order.");
            }
            // A cancellation of an order Tiendanube no longer returns is mapped from the webhook body itself.
        }

        ConnectorOrder order;
        try {
            order = map(type, normalisedTopic, document);
        } catch (InvalidRequestException unreadable) {
            return Receipt.of(400, "INVALID_PAYLOAD", "The body is not an order this connector can read.");
        }

        String payload = new String(payloadBytes, StandardCharsets.UTF_8);
        return runtime.runAs(bound.get(), () -> {
            Optional<OrderConnectorEvent> event = intake.record(connector, normalisedTopic, order.externalId(),
                    order.externalNumber(), payload, order.updatedAt());
            if (event.isEmpty()) {
                return Receipt.of(200, "DUPLICATE", "This delivery was already received.");
            }
            OrderConnectorEvent done = intake.process(connector, event.get().id(), order, bound.get().scope(),
                    bound.get().principal().id());
            return new Receipt(200, done.status().name(), done.id(), done.orderNumber(),
                    done.status() == ConnectorEventStatus.FAILED ? done.detail() : null);
        });
    }

    /** One place that knows which mapper reads which platform's webhook document. */
    static ConnectorOrder map(OrderConnectorType type, String topic, JsonNode document) {
        return switch (type) {
            case SHOPIFY -> ShopifyOrderMapper.map(topic, document);
            case WOOCOMMERCE -> WooCommerceOrderMapper.map(topic, document);
            case JUMPSELLER -> JumpsellerOrderMapper.map(topic, document);
            case TIENDANUBE -> TiendanubeOrderMapper.map(topic, document);
            case ODOO, SAP_B1 -> throw new IllegalArgumentException(type + " is pulled, not pushed");
        };
    }

    /** The topics a webhook platform acts on; anything else is acknowledged and ignored. */
    static Set<String> topicsOf(OrderConnectorType type) {
        return switch (type) {
            case SHOPIFY -> ShopifyOrderMapper.TOPICS;
            case WOOCOMMERCE -> WooCommerceOrderMapper.TOPICS;
            case JUMPSELLER -> JumpsellerOrderMapper.TOPICS;
            case TIENDANUBE -> TiendanubeOrderMapper.TOPICS;
            case ODOO, SAP_B1 -> Set.of();
        };
    }

    /**
     * The event name, lower case. Tiendanube puts it in the body ({@code "event": "order/created"}); a
     * Jumpseller delivery without its event header is read as {@code order_updated} - the order's own status
     * still decides whether it creates, holds or is skipped.
     */
    static String normaliseTopic(OrderConnectorType type, String header, JsonNode document) {
        String topic = type == OrderConnectorType.TIENDANUBE ? ConnectorJson.text(document, "event") : header;
        if ((topic == null || topic.isBlank()) && type == OrderConnectorType.JUMPSELLER) {
            topic = JumpsellerOrderMapper.TOPIC_UPDATED;
        }
        return topic == null ? "" : topic.strip().toLowerCase(Locale.ROOT);
    }

    private static boolean isWooPing(String topic, byte[] body) {
        if (topic != null && !topic.isBlank()) {
            return false;
        }
        String text = new String(body, StandardCharsets.UTF_8).strip();
        return text.isEmpty() || text.startsWith("webhook_id=");
    }
}
