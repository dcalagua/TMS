package com.ebim.tms.integration.connector.application;

import static com.ebim.tms.integration.connector.application.ConnectorJson.array;
import static com.ebim.tms.integration.connector.application.ConnectorJson.child;
import static com.ebim.tms.integration.connector.application.ConnectorJson.decimal;
import static com.ebim.tms.integration.connector.application.ConnectorJson.lower;
import static com.ebim.tms.integration.connector.application.ConnectorJson.many2oneId;
import static com.ebim.tms.integration.connector.application.ConnectorJson.many2oneName;
import static com.ebim.tms.integration.connector.application.ConnectorJson.text;
import static com.ebim.tms.integration.connector.application.ConnectorJson.utcDateTime;
import static com.ebim.tms.integration.connector.application.ShopifyOrderMapper.firstNonNull;

import com.ebim.tms.shared.api.InvalidRequestException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/**
 * An Odoo outgoing delivery ({@code stock.picking} with {@code picking_type_code = outgoing}) as a
 * {@link ConnectorOrder}.
 *
 * <p>The input is the document {@link OdooPollService} assembles from four {@code search_read} answers
 * and stores as the event payload, so a retry maps exactly what was read:
 *
 * <pre>
 *   { "picking":  { id, name, state, origin, scheduled_date, date_deadline, create_date, write_date,
 *                   partner_id: [id, name], note },
 *     "partner":  { name, commercial_company_name, street, street2, city, state_id: [id, name], zip,
 *                   country_code, phone, mobile, email, partner_latitude, partner_longitude },
 *     "moves":    [ { product_id: [id, "[SKU] Name"], product_uom_qty, product_uom: [id, "Units"], name } ],
 *     "products": [ { id, default_code, name, weight, volume } ] }
 * </pre>
 *
 * <ul>
 *   <li>identity: the picking {@code id}; {@code name} ("WH/OUT/00012") and {@code origin} (the sale
 *       order, "S00042") are what people call it;</li>
 *   <li>status: {@code state}; the connector's cancel statuses (default {@code cancel}) hold the order;</li>
 *   <li>when: {@code date_deadline}, else {@code scheduled_date}, as a date in the company's zone - Odoo
 *       stores every datetime in UTC;</li>
 *   <li>what: one line per move; {@code default_code} is the material code (else {@code ODOO-<product id>}),
 *       {@code weight}/{@code volume} per unit from the product.</li>
 * </ul>
 */
public final class OdooPickingMapper {

    public static final String TOPIC = "stock.picking";

    private OdooPickingMapper() {
    }

    public static ConnectorOrder map(JsonNode document, ZoneId zone) {
        JsonNode picking = child(document, "picking");
        String id = text(picking, "id");
        if (id == null) {
            throw new InvalidRequestException("The Odoo delivery has no id.");
        }
        JsonNode partner = child(document, "partner");

        Map<Integer, JsonNode> products = new HashMap<>();
        for (JsonNode product : array(document, "products")) {
            Integer productId = many2oneId(product, "id");
            if (productId != null) {
                products.put(productId, product);
            }
        }

        List<ConnectorOrder.Line> lines = new ArrayList<>();
        for (JsonNode move : array(document, "moves")) {
            BigDecimal quantity = decimal(move, "product_uom_qty");
            if (quantity == null || quantity.signum() <= 0) {
                continue;
            }
            Integer productId = many2oneId(move, "product_id");
            JsonNode product = productId == null ? null : products.get(productId);
            String sku = text(product, "default_code");
            if (sku == null) {
                sku = "ODOO-" + (productId == null ? text(move, "id") : productId);
            }
            String description = firstNonNull(text(product, "name"), many2oneName(move, "product_id"),
                    text(move, "name"), sku);
            lines.add(new ConnectorOrder.Line(sku, description, quantity, uom(many2oneName(move, "product_uom")),
                    positive(decimal(product, "weight")), positive(decimal(product, "volume"))));
        }

        String partnerName = firstNonNull(text(partner, "name"), many2oneName(picking, "partner_id"));
        String company = text(partner, "commercial_company_name");
        ConnectorOrder.Address address = partner == null ? null : new ConnectorOrder.Address(
                company != null && !company.equals(partnerName) ? company + " - " + partnerName : partnerName,
                text(partner, "street"),
                text(partner, "street2"),
                text(partner, "city"),
                many2oneName(partner, "state_id"),
                text(partner, "zip"),
                text(partner, "country_code"),
                nonZero(decimal(partner, "partner_latitude")),
                nonZero(decimal(partner, "partner_longitude")));

        String origin = text(picking, "origin");
        return new ConnectorOrder(
                id,
                origin == null ? text(picking, "name") : text(picking, "name") + " (" + origin + ")",
                false,
                lower(text(picking, "state")),
                utcDateTime(text(picking, "create_date")),
                utcDateTime(text(picking, "write_date")),
                requestedDate(picking, zone),
                partnerName,
                firstNonNull(text(partner, "mobile"), text(partner, "phone")),
                text(partner, "email"),
                address,
                lines,
                null,
                text(picking, "note"));
    }

    private static LocalDate requestedDate(JsonNode picking, ZoneId zone) {
        OffsetDateTime when = utcDateTime(firstNonNull(text(picking, "date_deadline"), text(picking, "scheduled_date")));
        return when == null ? null : when.atZoneSameInstant(zone).toLocalDate();
    }

    /** "Units" / "kg" / "Dozens" -> a TMS unit code of at most 16 characters. */
    private static String uom(String name) {
        if (name == null) {
            return "UN";
        }
        String code = name.strip().toUpperCase(java.util.Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (code.isEmpty() || code.equals("UNITS") || code.equals("UNIDADES") || code.equals("UNIT")) {
            return "UN";
        }
        return code.length() > 16 ? code.substring(0, 16) : code;
    }

    private static BigDecimal positive(BigDecimal value) {
        return value == null || value.signum() <= 0 ? null : value;
    }

    /** Odoo answers 0.0 for a partner that was never geolocated; (0, 0) is not a customer. */
    private static BigDecimal nonZero(BigDecimal value) {
        return value == null || value.signum() == 0 ? null : value;
    }
}
