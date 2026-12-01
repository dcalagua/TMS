package com.ebim.tms.integration.connector.application;

import static com.ebim.tms.integration.connector.application.ConnectorJson.array;
import static com.ebim.tms.integration.connector.application.ConnectorJson.child;
import static com.ebim.tms.integration.connector.application.ConnectorJson.date;
import static com.ebim.tms.integration.connector.application.ConnectorJson.decimal;
import static com.ebim.tms.integration.connector.application.ConnectorJson.flexibleDateTime;
import static com.ebim.tms.integration.connector.application.ConnectorJson.joined;
import static com.ebim.tms.integration.connector.application.ConnectorJson.text;
import static com.ebim.tms.integration.connector.application.ShopifyOrderMapper.firstNonNull;

import com.ebim.tms.shared.api.InvalidRequestException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/**
 * A Jumpseller order (webhook events {@code order_created}, {@code order_updated}, {@code order_paid},
 * {@code order_canceled}, ADR-038 addendum V92) as a {@link ConnectorOrder}.
 *
 * <p>The webhook body is the order as the Jumpseller API returns it, {@code {"order": {...}}}; a body that is
 * the order itself is read the same way.
 *
 * <ul>
 *   <li>identity: {@code id}; the shop shows the same number ({@code #10423});</li>
 *   <li>status: {@code status} ({@code "Paid"}, {@code "Pending Payment"}, {@code "Canceled"},
 *       {@code "Abandoned"}) normalised to {@code paid}, {@code pending_payment}, ...; the
 *       {@code order_canceled} event is a cancellation outright;</li>
 *   <li>times: {@code created_at} / {@code updated_at} ({@code 2026-11-28 15:15:30 UTC});</li>
 *   <li>where: {@code shipping_address} - {@code address} + {@code street_number}, {@code complement},
 *       {@code municipality} (the comuna / distrito, more precise than {@code city}), {@code region},
 *       {@code postal}, {@code country} (ISO code) and coordinates when the shop has them;</li>
 *   <li>who: the address's {@code name} + {@code surname}, else {@code customer.fullname}; phone and email
 *       from the address and the customer;</li>
 *   <li>what: {@code products} - {@code sku} (else {@code JUMPSELLER-<variant|product>}), {@code name},
 *       {@code qty}, {@code weight} per unit in kg (Jumpseller's default unit);</li>
 *   <li>when: an {@code additional_fields} entry labelled like a delivery date, else nothing.</li>
 * </ul>
 */
public final class JumpsellerOrderMapper {

    public static final String TOPIC_CREATED = "order_created";
    public static final String TOPIC_UPDATED = "order_updated";
    public static final String TOPIC_PAID = "order_paid";
    public static final String TOPIC_CANCELED = "order_canceled";
    /** The events a Jumpseller connector acts on; anything else is acknowledged and ignored. */
    public static final Set<String> TOPICS = Set.of(TOPIC_CREATED, TOPIC_UPDATED, TOPIC_PAID, TOPIC_CANCELED);

    private JumpsellerOrderMapper() {
    }

    public static ConnectorOrder map(String topic, JsonNode body) {
        JsonNode wrapped = child(body, "order");
        JsonNode order = wrapped != null && wrapped.isObject() ? wrapped : body;
        String id = text(order, "id");
        if (id == null) {
            throw new InvalidRequestException("The Jumpseller order has no id.");
        }
        String status = status(text(order, "status"));
        boolean cancelled = TOPIC_CANCELED.equals(topic) || "canceled".equals(status) || "cancelled".equals(status);

        JsonNode shipping = child(order, "shipping_address");
        JsonNode customer = child(order, "customer");
        String customerName = firstNonNull(joined(" ", text(shipping, "name"), text(shipping, "surname")),
                text(customer, "fullname"), joined(" ", text(customer, "name"), text(customer, "surname")));

        ConnectorOrder.Address address = shipping == null ? null : new ConnectorOrder.Address(
                firstNonNull(text(shipping, "company"), customerName),
                joined(" ", text(shipping, "address"), text(shipping, "street_number")),
                text(shipping, "complement"),
                firstNonNull(text(shipping, "municipality"), text(shipping, "city")),
                firstNonNull(text(shipping, "region"), text(shipping, "city")),
                text(shipping, "postal"),
                countryCode(firstNonNull(text(shipping, "country_code"), text(shipping, "country"))),
                nonZero(decimal(shipping, "latitude")),
                nonZero(decimal(shipping, "longitude")));

        List<ConnectorOrder.Line> lines = new ArrayList<>();
        for (JsonNode product : array(order, "products")) {
            BigDecimal quantity = firstNonNull(decimal(product, "qty"), decimal(product, "quantity"));
            if (quantity == null || quantity.signum() <= 0) {
                continue;
            }
            String sku = text(product, "sku");
            if (sku == null) {
                sku = "JUMPSELLER-" + firstNonNull(text(product, "variant_id"), text(product, "id"));
            }
            BigDecimal weight = decimal(product, "weight");
            lines.add(new ConnectorOrder.Line(sku, firstNonNull(text(product, "name"), sku), quantity, "UN",
                    weight == null || weight.signum() <= 0 ? null : weight, null));
        }

        return new ConnectorOrder(
                id,
                "#" + id,
                cancelled,
                status,
                flexibleDateTime(order, "created_at"),
                flexibleDateTime(order, "updated_at"),
                requestedDate(order),
                customerName,
                firstNonNull(text(shipping, "phone"), text(customer, "phone")),
                firstNonNull(text(customer, "email"), text(order, "email")),
                address,
                lines,
                null,
                text(order, "additional_information"));
    }

    /** "Pending Payment" -> "pending_payment". */
    static String status(String value) {
        if (value == null) {
            return null;
        }
        return value.strip().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
    }

    /** Jumpseller writes the ISO code in {@code country}; a full name is left for the default country. */
    private static String countryCode(String value) {
        return value != null && value.strip().matches("[A-Za-z]{2}") ? value.strip().toUpperCase(Locale.ROOT) : null;
    }

    private static LocalDate requestedDate(JsonNode order) {
        for (JsonNode field : array(order, "additional_fields")) {
            if (ConnectorJson.isDeliveryDateKey(firstNonNull(text(field, "label"), text(field, "name")))) {
                LocalDate date = date(text(field, "value"));
                if (date != null) {
                    return date;
                }
            }
        }
        return null;
    }

    private static BigDecimal nonZero(BigDecimal value) {
        return value == null || value.signum() == 0 ? null : value;
    }
}
