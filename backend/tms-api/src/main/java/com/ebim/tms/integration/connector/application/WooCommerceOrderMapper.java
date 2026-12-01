package com.ebim.tms.integration.connector.application;

import static com.ebim.tms.integration.connector.application.ConnectorJson.array;
import static com.ebim.tms.integration.connector.application.ConnectorJson.child;
import static com.ebim.tms.integration.connector.application.ConnectorJson.date;
import static com.ebim.tms.integration.connector.application.ConnectorJson.decimal;
import static com.ebim.tms.integration.connector.application.ConnectorJson.joined;
import static com.ebim.tms.integration.connector.application.ConnectorJson.lower;
import static com.ebim.tms.integration.connector.application.ConnectorJson.text;
import static com.ebim.tms.integration.connector.application.ConnectorJson.utcDateTime;
import static com.ebim.tms.integration.connector.application.ShopifyOrderMapper.firstNonNull;

import com.ebim.tms.shared.api.InvalidRequestException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/**
 * A WooCommerce REST v3 order (webhook topics {@code order.created}, {@code order.updated},
 * {@code order.deleted}) as a {@link ConnectorOrder}.
 *
 * <ul>
 *   <li>identity: {@code id}; {@code number} is what the shop shows;</li>
 *   <li>status: {@code status} ({@code processing}, {@code completed}, {@code cancelled}, ...);
 *       {@code order.deleted} carries only the id and is a cancellation;</li>
 *   <li>times: the {@code *_gmt} fields, which WooCommerce documents as UTC;</li>
 *   <li>where: {@code shipping}, falling back to {@code billing} when the shop collects no shipping
 *       address (a store with local delivery only often does not);</li>
 *   <li>what: {@code line_items} - {@code sku} (else {@code WOO-<product>[-<variation>]}), {@code name},
 *       {@code quantity}. WooCommerce puts no weight on a line; the warehouse profile of the SKU, when one
 *       exists, supplies it (ADR-022);</li>
 *   <li>when: a {@code meta_data} entry keyed like a delivery date (delivery-date plugins), else nothing.</li>
 * </ul>
 */
public final class WooCommerceOrderMapper {

    public static final String TOPIC_CREATED = "order.created";
    public static final String TOPIC_UPDATED = "order.updated";
    public static final String TOPIC_DELETED = "order.deleted";
    public static final Set<String> TOPICS = Set.of(TOPIC_CREATED, TOPIC_UPDATED, TOPIC_DELETED);

    private WooCommerceOrderMapper() {
    }

    public static ConnectorOrder map(String topic, JsonNode order) {
        String id = text(order, "id");
        if (id == null) {
            throw new InvalidRequestException("The WooCommerce order has no id.");
        }
        if (TOPIC_DELETED.equals(topic)) {
            return new ConnectorOrder(id, id, true, "deleted", null, null, null, null, null, null, null, List.of(),
                    null, null);
        }
        JsonNode shipping = child(order, "shipping");
        JsonNode billing = child(order, "billing");
        JsonNode where = hasAddress(shipping) ? shipping : billing;

        String customerName = joined(" ", text(where, "first_name"), text(where, "last_name"));
        if (customerName == null) {
            customerName = joined(" ", text(billing, "first_name"), text(billing, "last_name"));
        }
        String company = text(where, "company");
        ConnectorOrder.Address address = where == null ? null : new ConnectorOrder.Address(
                company != null ? company : customerName,
                text(where, "address_1"),
                text(where, "address_2"),
                text(where, "city"),
                text(where, "state"),
                text(where, "postcode"),
                text(where, "country"),
                null,
                null);

        List<ConnectorOrder.Line> lines = new ArrayList<>();
        for (JsonNode item : array(order, "line_items")) {
            BigDecimal quantity = decimal(item, "quantity");
            if (quantity == null || quantity.signum() <= 0) {
                continue;
            }
            String sku = text(item, "sku");
            if (sku == null) {
                String variation = text(item, "variation_id");
                sku = "WOO-" + text(item, "product_id") + (variation == null || "0".equals(variation) ? "" : "-" + variation);
            }
            lines.add(new ConnectorOrder.Line(sku, firstNonNull(text(item, "name"), sku), quantity, "UN", null, null));
        }

        return new ConnectorOrder(
                id,
                firstNonNull(text(order, "number"), id),
                false,
                lower(text(order, "status")),
                utcDateTime(text(order, "date_created_gmt")),
                utcDateTime(text(order, "date_modified_gmt")),
                requestedDate(order),
                customerName,
                firstNonNull(text(shipping, "phone"), text(billing, "phone")),
                text(billing, "email"),
                address,
                lines,
                null,
                text(order, "customer_note"));
    }

    private static boolean hasAddress(JsonNode address) {
        return address != null && (text(address, "address_1") != null || text(address, "city") != null);
    }

    private static LocalDate requestedDate(JsonNode order) {
        for (JsonNode meta : array(order, "meta_data")) {
            if (ConnectorJson.isDeliveryDateKey(text(meta, "key"))) {
                LocalDate date = date(text(meta, "value"));
                if (date != null) {
                    return date;
                }
            }
        }
        return null;
    }
}
