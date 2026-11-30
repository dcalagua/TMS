package com.ebim.tms.integration.connector.application;

import static com.ebim.tms.integration.connector.application.ConnectorJson.array;
import static com.ebim.tms.integration.connector.application.ConnectorJson.bool;
import static com.ebim.tms.integration.connector.application.ConnectorJson.child;
import static com.ebim.tms.integration.connector.application.ConnectorJson.date;
import static com.ebim.tms.integration.connector.application.ConnectorJson.decimal;
import static com.ebim.tms.integration.connector.application.ConnectorJson.joined;
import static com.ebim.tms.integration.connector.application.ConnectorJson.lower;
import static com.ebim.tms.integration.connector.application.ConnectorJson.offsetDateTime;
import static com.ebim.tms.integration.connector.application.ConnectorJson.text;

import com.ebim.tms.shared.api.InvalidRequestException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/**
 * A Shopify Admin API order (webhook topics {@code orders/create}, {@code orders/updated},
 * {@code orders/cancelled}) as a {@link ConnectorOrder}.
 *
 * <ul>
 *   <li>identity: {@code id} (numeric, stable); {@code name} ("#1001") is what the shop calls it;</li>
 *   <li>status: {@code financial_status}; {@code cancelled_at} or the cancel topic is a cancellation;</li>
 *   <li>where: {@code shipping_address}, with {@code latitude}/{@code longitude} when Shopify geocoded it;</li>
 *   <li>who: the shipping name, then the customer's; phone from the address, the order, the customer;</li>
 *   <li>what: {@code line_items} that require shipping - {@code sku} (else {@code SHOPIFY-<variant>}),
 *       {@code title} + {@code variant_title}, {@code quantity}, {@code grams} per unit;</li>
 *   <li>when: a {@code note_attributes} entry named like a delivery date, else nothing (the
 *       connector's offset applies).</li>
 * </ul>
 */
public final class ShopifyOrderMapper {

    public static final String TOPIC_CREATE = "orders/create";
    public static final String TOPIC_UPDATED = "orders/updated";
    public static final String TOPIC_CANCELLED = "orders/cancelled";
    /** The topics a Shopify connector acts on; anything else is acknowledged and ignored. */
    public static final Set<String> TOPICS = Set.of(TOPIC_CREATE, TOPIC_UPDATED, TOPIC_CANCELLED);

    private static final BigDecimal GRAMS_PER_KG = BigDecimal.valueOf(1000);

    private ShopifyOrderMapper() {
    }

    public static ConnectorOrder map(String topic, JsonNode order) {
        String id = text(order, "id");
        if (id == null) {
            throw new InvalidRequestException("The Shopify order has no id.");
        }
        JsonNode shipping = child(order, "shipping_address");
        JsonNode customer = child(order, "customer");
        boolean cancelled = TOPIC_CANCELLED.equals(topic) || text(order, "cancelled_at") != null;

        String customerName = joined(" ", text(shipping, "first_name"), text(shipping, "last_name"));
        if (customerName == null) {
            customerName = text(shipping, "name");
        }
        if (customerName == null) {
            customerName = joined(" ", text(customer, "first_name"), text(customer, "last_name"));
        }
        String company = text(shipping, "company");

        ConnectorOrder.Address address = shipping == null ? null : new ConnectorOrder.Address(
                company != null ? company : customerName,
                text(shipping, "address1"),
                text(shipping, "address2"),
                text(shipping, "city"),
                text(shipping, "province"),
                text(shipping, "zip"),
                text(shipping, "country_code"),
                decimal(shipping, "latitude"),
                decimal(shipping, "longitude"));

        String phone = firstNonNull(text(shipping, "phone"), text(order, "phone"), text(customer, "phone"));
        String email = firstNonNull(text(order, "email"), text(order, "contact_email"), text(customer, "email"));

        List<ConnectorOrder.Line> lines = new ArrayList<>();
        for (JsonNode item : array(order, "line_items")) {
            if (!bool(item, "requires_shipping", true)) {
                continue; // a gift card or a service: nothing travels
            }
            BigDecimal quantity = decimal(item, "quantity");
            if (quantity == null || quantity.signum() <= 0) {
                continue;
            }
            String sku = text(item, "sku");
            if (sku == null) {
                String variant = firstNonNull(text(item, "variant_id"), text(item, "product_id"), text(item, "id"));
                sku = "SHOPIFY-" + variant;
            }
            String description = firstNonNull(joined(" - ", text(item, "title"), text(item, "variant_title")),
                    text(item, "name"), sku);
            BigDecimal grams = decimal(item, "grams");
            BigDecimal unitWeight = grams == null || grams.signum() <= 0 ? null
                    : grams.divide(GRAMS_PER_KG, 4, RoundingMode.HALF_UP);
            lines.add(new ConnectorOrder.Line(sku, description, quantity, "UN", unitWeight, null));
        }

        BigDecimal totalGrams = decimal(order, "total_weight");
        BigDecimal totalWeightKg = totalGrams == null || totalGrams.signum() <= 0 ? null
                : totalGrams.divide(GRAMS_PER_KG, 3, RoundingMode.HALF_UP);

        return new ConnectorOrder(
                id,
                firstNonNull(text(order, "name"), text(order, "order_number"), id),
                cancelled,
                lower(text(order, "financial_status")),
                offsetDateTime(order, "created_at"),
                offsetDateTime(order, "updated_at"),
                requestedDate(order),
                customerName,
                phone,
                email,
                address,
                lines,
                totalWeightKg,
                text(order, "note"));
    }

    private static LocalDate requestedDate(JsonNode order) {
        for (JsonNode attribute : array(order, "note_attributes")) {
            if (ConnectorJson.isDeliveryDateKey(text(attribute, "name"))) {
                LocalDate date = date(text(attribute, "value"));
                if (date != null) {
                    return date;
                }
            }
        }
        return null;
    }

    @SafeVarargs
    static <T> T firstNonNull(T... values) {
        for (T value : values) {
            if (value != null) {
                return value;
            }
        }
        return null;
    }
}
