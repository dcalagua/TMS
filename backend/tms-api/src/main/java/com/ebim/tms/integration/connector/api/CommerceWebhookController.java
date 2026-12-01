package com.ebim.tms.integration.connector.api;

import com.ebim.tms.integration.connector.application.CommerceWebhookService;
import com.ebim.tms.integration.connector.domain.OrderConnectorType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Where Shopify, WooCommerce, Jumpseller and Tiendanube deliver their order webhooks (ADR-038, V87/V92).
 *
 * <p>On {@code OrderConnectorWebhookSecurityConfig}'s chain, which reads no credential: a shop cannot
 * send a bearer token, it signs the body. The body is therefore taken as {@code byte[]} - the exact bytes
 * the signature covers, before any JSON parsing could reorder or reformat them - and
 * {@link CommerceWebhookService} verifies the signature before it reads or writes anything else.
 */
@RestController
@RequestMapping("/integration/v1/connectors/{connectorId}")
@Tag(name = "Order connector webhooks",
        description = "Signed order webhooks from Shopify, WooCommerce, Jumpseller and Tiendanube (ADR-038)")
public class CommerceWebhookController {

    private final CommerceWebhookService service;

    public CommerceWebhookController(CommerceWebhookService service) {
        this.service = service;
    }

    @PostMapping(value = "/shopify", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Shopify order webhook",
            description = "Topics orders/create, orders/updated, orders/cancelled. Verified with X-Shopify-Hmac-Sha256.")
    public ResponseEntity<Map<String, Object>> shopify(@PathVariable UUID connectorId,
            @RequestHeader(name = "X-Shopify-Topic", required = false) String topic,
            @RequestHeader(name = "X-Shopify-Hmac-Sha256", required = false) String signature,
            @RequestBody(required = false) byte[] body) {
        return answer(service.receive(connectorId, OrderConnectorType.SHOPIFY, topic, signature, body));
    }

    @PostMapping(value = "/woocommerce", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "WooCommerce order webhook",
            description = "Topics order.created, order.updated, order.deleted. Verified with X-WC-Webhook-Signature.")
    public ResponseEntity<Map<String, Object>> woocommerce(@PathVariable UUID connectorId,
            @RequestHeader(name = "X-WC-Webhook-Topic", required = false) String topic,
            @RequestHeader(name = "X-WC-Webhook-Signature", required = false) String signature,
            @RequestBody(required = false) byte[] body) {
        return answer(service.receive(connectorId, OrderConnectorType.WOOCOMMERCE, topic, signature, body));
    }

    @PostMapping(value = "/jumpseller", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Jumpseller order webhook",
            description = "Events order_created, order_updated, order_paid, order_canceled. Verified with "
                    + "Jumpseller-Hmac-Sha256 (base64 HMAC-SHA256 of the body under the store's hooks token).")
    public ResponseEntity<Map<String, Object>> jumpseller(@PathVariable UUID connectorId,
            @RequestHeader(name = "Jumpseller-Event", required = false) String topic,
            @RequestHeader(name = "Jumpseller-Hmac-Sha256", required = false) String signature,
            @RequestBody(required = false) byte[] body) {
        return answer(service.receive(connectorId, OrderConnectorType.JUMPSELLER, topic, signature, body));
    }

    @PostMapping(value = "/tiendanube", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Tiendanube / Nuvemshop order webhook",
            description = "Events order/created, order/updated, order/paid, order/cancelled (in the body). Verified "
                    + "with x-linkedstore-hmac-sha256 (HMAC-SHA256 of the body under the app secret); the order is "
                    + "then read from the Tiendanube API.")
    public ResponseEntity<Map<String, Object>> tiendanube(@PathVariable UUID connectorId,
            @RequestHeader(name = "x-linkedstore-hmac-sha256", required = false) String signature,
            @RequestBody(required = false) byte[] body) {
        return answer(service.receive(connectorId, OrderConnectorType.TIENDANUBE, null, signature, body));
    }

    private static ResponseEntity<Map<String, Object>> answer(CommerceWebhookService.Receipt receipt) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("result", receipt.result());
        if (receipt.eventId() != null) {
            body.put("eventId", receipt.eventId());
        }
        if (receipt.orderNumber() != null) {
            body.put("orderNumber", receipt.orderNumber());
        }
        if (receipt.detail() != null) {
            body.put("detail", receipt.detail());
        }
        return ResponseEntity.status(receipt.httpStatus()).contentType(MediaType.APPLICATION_JSON).body(body);
    }
}
