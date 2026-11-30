package com.ebim.tms.integration.connector.application;

import com.ebim.tms.integration.application.WebhookSecretVault;
import com.ebim.tms.integration.connector.domain.ConnectorEventStatus;
import com.ebim.tms.integration.connector.domain.OrderConnector;
import com.ebim.tms.integration.connector.domain.OrderConnectorEvent;
import com.ebim.tms.integration.connector.domain.OrderConnectorType;
import com.ebim.tms.integration.connector.domain.WebhookSignature;
import com.ebim.tms.integration.connector.infrastructure.OrderConnectorDirectory;
import com.ebim.tms.shared.api.InvalidRequestException;
import java.nio.charset.StandardCharsets;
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
 * Receives a Shopify or WooCommerce webhook for one connector (ADR-038).
 *
 * <h2>Order of the checks, and why</h2>
 *
 * <ol>
 *   <li><b>Which connector</b> - the id in the URL, resolved on the owner connection
 *       ({@link OrderConnectorDirectory}). Unknown, of another type, or whose company or credential is
 *       inactive: {@code 404}, all alike.</li>
 *   <li><b>Is it really the shop</b> - {@code base64(HMAC-SHA256(secret, raw body))} against the header,
 *       before anything else is read or written. A wrong or missing signature is {@code 401} and leaves no
 *       trace but a log line: a caller who does not hold the secret does not get to fill the event log.</li>
 *   <li><b>May this tenant write</b> - suspension (ADR-021, {@code 423}) and commercial access (ADR-017),
 *       exactly as the partner chain applies them, and the connector's own switch ({@code 409} while it is
 *       disabled, so the platform keeps retrying and nothing is lost while it is off).</li>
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

    private final OrderConnectorDirectory directory;
    private final OrderConnectorRuntime runtime;
    private final OrderConnectorIntakeService intake;
    private final WebhookSecretVault vault;
    private final ObjectMapper json;

    public CommerceWebhookService(OrderConnectorDirectory directory, OrderConnectorRuntime runtime,
            OrderConnectorIntakeService intake, WebhookSecretVault vault, ObjectMapper json) {
        this.directory = directory;
        this.runtime = runtime;
        this.intake = intake;
        this.vault = vault;
        this.json = json;
    }

    /** What the webhook controller answers. */
    public record Receipt(int httpStatus, String result, UUID eventId, String orderNumber, String detail) {

        static Receipt of(int httpStatus, String result, String detail) {
            return new Receipt(httpStatus, result, null, null, detail);
        }
    }

    /**
     * @param topic     {@code X-Shopify-Topic} / {@code X-WC-Webhook-Topic}
     * @param signature {@code X-Shopify-Hmac-Sha256} / {@code X-WC-Webhook-Signature}
     * @param body      the raw bytes, exactly as received
     */
    public Receipt receive(UUID connectorId, OrderConnectorType type, String topic, String signature, byte[] body) {
        Optional<OrderConnectorDirectory.ResolvedConnector> resolved = directory.resolve(connectorId)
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
        if (!WebhookSignature.verifies(raw, vault.open(connector.secretCiphertext()), signature)) {
            log.warn("Order connector {} ({}) refused a webhook: signature missing or wrong", connectorId, type);
            return Receipt.of(401, "INVALID_SIGNATURE", "The webhook signature does not verify.");
        }

        runtime.requireOperational(bound.get().scope());
        if (!connector.enabled()) {
            return Receipt.of(409, "DISABLED", "This connector is switched off in TMS; the delivery was not stored.");
        }

        String normalisedTopic = topic == null ? "" : topic.strip().toLowerCase(java.util.Locale.ROOT);
        Set<String> topics = type == OrderConnectorType.SHOPIFY ? ShopifyOrderMapper.TOPICS : WooCommerceOrderMapper.TOPICS;
        if (!topics.contains(normalisedTopic)) {
            return Receipt.of(200, "IGNORED", "Topic '" + normalisedTopic + "' is not one this connector acts on.");
        }

        JsonNode document;
        ConnectorOrder order;
        try {
            document = json.readTree(raw);
            order = map(type, normalisedTopic, document);
        } catch (JacksonException | InvalidRequestException unreadable) {
            return Receipt.of(400, "INVALID_PAYLOAD", "The body is not an order this connector can read.");
        }

        String payload = new String(raw, StandardCharsets.UTF_8);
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

    /** One place that knows which mapper reads which platform. */
    static ConnectorOrder map(OrderConnectorType type, String topic, JsonNode document) {
        return switch (type) {
            case SHOPIFY -> ShopifyOrderMapper.map(topic, document);
            case WOOCOMMERCE -> WooCommerceOrderMapper.map(topic, document);
            case ODOO -> throw new IllegalArgumentException("Odoo is pulled, not pushed");
        };
    }

    private static boolean isWooPing(String topic, byte[] body) {
        if (topic != null && !topic.isBlank()) {
            return false;
        }
        String text = new String(body, StandardCharsets.UTF_8).strip();
        return text.isEmpty() || text.startsWith("webhook_id=");
    }
}
