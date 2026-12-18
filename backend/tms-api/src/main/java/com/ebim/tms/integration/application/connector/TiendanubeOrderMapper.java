package com.ebim.tms.integration.application.connector;

import static com.ebim.tms.integration.application.connector.ConnectorJson.array;
import static com.ebim.tms.integration.application.connector.ConnectorJson.child;
import static com.ebim.tms.integration.application.connector.ConnectorJson.decimal;
import static com.ebim.tms.integration.application.connector.ConnectorJson.flexibleDateTime;
import static com.ebim.tms.integration.application.connector.ConnectorJson.joined;
import static com.ebim.tms.integration.application.connector.ConnectorJson.lower;
import static com.ebim.tms.integration.application.connector.ConnectorJson.text;
import static com.ebim.tms.integration.application.connector.ShopifyOrderMapper.firstNonNull;

import com.ebim.tms.integration.application.port.TiendanubeGateway;
import com.ebim.tms.shared.api.InvalidRequestException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/**
 * A Tiendanube / Nuvemshop order as its REST API returns it ({@code GET /v1/{store_id}/orders/{id}},
 * ADR-038 addendum V92) as a {@link ConnectorOrder}.
 *
 * <p>Tiendanube's webhook carries only {@code {store_id, event, id}}; {@code CommerceWebhookService} reads the
 * order through {@link TiendanubeGateway} and stores <b>that</b> answer as the event payload, so a retry maps
 * exactly what was read and a changed order is a new event (its bytes differ).
 *
 * <ul>
 *   <li>identity: {@code id}; {@code number} (1458) is what the shop shows;</li>
 *   <li>status: {@code payment_status} ({@code pending}, {@code authorized}, {@code paid}, {@code refunded},
 *       {@code voided}, ...); {@code status = cancelled}, a {@code cancelled_at} or the
 *       {@code order/cancelled} event is a cancellation;</li>
 *   <li>times: {@code created_at} / {@code updated_at} ({@code 2026-11-28T13:02:11+0000});</li>
 *   <li>where: {@code shipping_address} - {@code address} + {@code number}, {@code floor}, {@code locality}
 *       (the barrio), {@code city}, {@code province}, {@code zipcode}, {@code country} (ISO code);</li>
 *   <li>who: the address's {@code name}, else {@code contact_name} / {@code customer.name}; phone and email
 *       likewise;</li>
 *   <li>what: {@code products} - {@code sku} (else {@code TIENDANUBE-<variant>}), {@code name},
 *       {@code quantity}, {@code weight} per unit in kg and {@code width}/{@code height}/{@code depth} in cm
 *       (the unit volume when all three are there);</li>
 *   <li>when: Tiendanube has no delivery-date field; the connector's offset applies.</li>
 * </ul>
 */
public final class TiendanubeOrderMapper {

    public static final String TOPIC_CREATED = "order/created";
    public static final String TOPIC_UPDATED = "order/updated";
    public static final String TOPIC_PAID = "order/paid";
    public static final String TOPIC_CANCELLED = "order/cancelled";
    /** The events a Tiendanube connector acts on; anything else is acknowledged and ignored. */
    public static final Set<String> TOPICS = Set.of(TOPIC_CREATED, TOPIC_UPDATED, TOPIC_PAID, TOPIC_CANCELLED);

    private static final BigDecimal CM3_PER_M3 = BigDecimal.valueOf(1_000_000);

    private TiendanubeOrderMapper() {
    }

    public static ConnectorOrder map(String topic, JsonNode order) {
        String id = text(order, "id");
        if (id == null) {
            throw new InvalidRequestException("The Tiendanube order has no id.");
        }
        boolean cancelled = TOPIC_CANCELLED.equals(topic) || "cancelled".equals(lower(text(order, "status")))
                || text(order, "cancelled_at") != null;

        JsonNode shipping = child(order, "shipping_address");
        JsonNode customer = child(order, "customer");
        String customerName = firstNonNull(text(shipping, "name"), text(order, "contact_name"), text(customer, "name"));

        ConnectorOrder.Address address = shipping == null ? null : new ConnectorOrder.Address(
                customerName,
                joined(" ", text(shipping, "address"), text(shipping, "number")),
                joined(", ", text(shipping, "floor"), text(shipping, "locality")),
                text(shipping, "city"),
                text(shipping, "province"),
                text(shipping, "zipcode"),
                text(shipping, "country"),
                null,
                null);

        List<ConnectorOrder.Line> lines = new ArrayList<>();
        for (JsonNode product : array(order, "products")) {
            BigDecimal quantity = decimal(product, "quantity");
            if (quantity == null || quantity.signum() <= 0) {
                continue;
            }
            String sku = text(product, "sku");
            if (sku == null) {
                sku = "TIENDANUBE-" + firstNonNull(text(product, "variant_id"), text(product, "product_id"),
                        text(product, "id"));
            }
            lines.add(new ConnectorOrder.Line(sku, firstNonNull(text(product, "name"), sku), quantity, "UN",
                    positive(decimal(product, "weight")), volume(product)));
        }

        String number = text(order, "number");
        return new ConnectorOrder(
                id,
                number == null ? id : "#" + number,
                cancelled,
                lower(text(order, "payment_status")),
                flexibleDateTime(order, "created_at"),
                flexibleDateTime(order, "updated_at"),
                null,
                customerName,
                firstNonNull(text(shipping, "phone"), text(order, "contact_phone"), text(customer, "phone")),
                firstNonNull(text(order, "contact_email"), text(customer, "email")),
                address,
                lines,
                null,
                text(order, "note"));
    }

    /** cm x cm x cm per unit, in m3; null unless all three are positive. */
    private static BigDecimal volume(JsonNode product) {
        BigDecimal width = positive(decimal(product, "width"));
        BigDecimal height = positive(decimal(product, "height"));
        BigDecimal depth = positive(decimal(product, "depth"));
        if (width == null || height == null || depth == null) {
            return null;
        }
        BigDecimal cubic = width.multiply(height).multiply(depth).divide(CM3_PER_M3, 4, RoundingMode.HALF_UP);
        return cubic.signum() <= 0 ? null : cubic;
    }

    private static BigDecimal positive(BigDecimal value) {
        return value == null || value.signum() <= 0 ? null : value;
    }
}
