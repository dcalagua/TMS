package com.ebim.tms.integration.connector.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import tools.jackson.databind.JsonNode;

/**
 * Lenient reads over a platform's JSON, shared by the three mappers.
 *
 * <p>Lenient on purpose: a shop's payload is not ours, fields come and go between API versions, and
 * Odoo answers {@code false} for an empty field of any type. A field that is absent, null, {@code false}
 * or blank reads as {@code null}; the mapper decides whether that matters.
 */
final class ConnectorJson {

    private ConnectorJson() {
    }

    static JsonNode child(JsonNode node, String field) {
        if (node == null) {
            return null;
        }
        JsonNode value = node.get(field);
        return value == null || value.isNull() || value.isMissingNode() || value.isBoolean() ? null : value;
    }

    static String text(JsonNode node, String field) {
        return text(child(node, field));
    }

    static String text(JsonNode value) {
        if (value == null || value.isNull() || value.isMissingNode() || value.isBoolean()) {
            return null;
        }
        if (value.isString()) {
            String text = value.stringValue().strip();
            return text.isEmpty() ? null : text;
        }
        if (value.isNumber()) {
            return value.asString();
        }
        return null;
    }

    static BigDecimal decimal(JsonNode node, String field) {
        JsonNode value = child(node, field);
        if (value == null) {
            return null;
        }
        if (value.isNumber()) {
            return value.decimalValue();
        }
        String text = text(value);
        if (text == null) {
            return null;
        }
        try {
            return new BigDecimal(text.replace(',', '.'));
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    static boolean bool(JsonNode node, String field, boolean fallback) {
        if (node == null) {
            return fallback;
        }
        JsonNode value = node.get(field);
        return value != null && value.isBoolean() ? value.booleanValue() : fallback;
    }

    static List<JsonNode> array(JsonNode node, String field) {
        JsonNode value = child(node, field);
        List<JsonNode> items = new ArrayList<>();
        if (value != null && value.isArray()) {
            for (JsonNode item : value) {
                items.add(item);
            }
        }
        return items;
    }

    /** An ISO-8601 instant with an offset ({@code 2026-11-28T10:15:30-05:00}), as Shopify sends. */
    static OffsetDateTime offsetDateTime(JsonNode node, String field) {
        String text = text(node, field);
        if (text == null) {
            return null;
        }
        try {
            return OffsetDateTime.parse(text);
        } catch (DateTimeParseException notOffset) {
            return utcDateTime(text);
        }
    }

    /**
     * The other shapes a shop writes an instant in (V92), on top of {@link #offsetDateTime}'s ISO-8601:
     *
     * <ul>
     *   <li>Tiendanube: {@code 2026-11-28T10:15:30+0000} - an offset without its colon;</li>
     *   <li>Jumpseller: {@code 2026-11-28 15:15:30 UTC}, or {@code 2026-11-28 10:15:30 -0500}.</li>
     * </ul>
     *
     * Anything else that is a bare local date-time is read as UTC; what cannot be read is null.
     */
    static OffsetDateTime flexibleDateTime(JsonNode node, String field) {
        return flexibleDateTime(text(node, field));
    }

    static OffsetDateTime flexibleDateTime(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String text = raw.strip();
        try {
            return OffsetDateTime.parse(text);
        } catch (DateTimeParseException notIso) {
            // fall through to the shapes below
        }
        String normalised = text.replace(' ', 'T');
        if (normalised.endsWith("TUTC") || normalised.endsWith("TGMT")) {
            return utcDateTime(normalised.substring(0, normalised.length() - 4));
        }
        if (normalised.endsWith("Z")) {
            return utcDateTime(normalised.substring(0, normalised.length() - 1));
        }
        java.util.regex.Matcher offset = OFFSET_WITHOUT_COLON.matcher(normalised);
        if (offset.matches()) {
            try {
                return OffsetDateTime.parse(offset.group(1) + offset.group(2) + ":" + offset.group(3));
            } catch (DateTimeParseException unreadable) {
                return null;
            }
        }
        return utcDateTime(text);
    }

    /** {@code 2026-11-28T10:15:30+0000} or {@code 2026-11-28T10:15:30T-0500} (a space before the offset). */
    private static final java.util.regex.Pattern OFFSET_WITHOUT_COLON =
            java.util.regex.Pattern.compile("^(\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(?:\\.\\d+)?)T?([+-]\\d{2})(\\d{2})$");

    /**
     * A local date-time that the platform documents as UTC: WooCommerce's {@code *_gmt} fields
     * ({@code 2026-11-28T15:15:30}) and every Odoo datetime ({@code 2026-11-28 15:15:30}).
     */
    static OffsetDateTime utcDateTime(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(text.strip().replace(' ', 'T')).atOffset(ZoneOffset.UTC);
        } catch (DateTimeParseException unreadable) {
            return null;
        }
    }

    /** A {@code YYYY-MM-DD} (or a datetime whose date part is one), or null. */
    static LocalDate date(String text) {
        if (text == null || text.length() < 10) {
            return null;
        }
        try {
            return LocalDate.parse(text.substring(0, 10));
        } catch (DateTimeParseException unreadable) {
            return null;
        }
    }

    /** Odoo's many2one: {@code [id, "display name"]} or {@code false}. */
    static Integer many2oneId(JsonNode node, String field) {
        JsonNode value = child(node, field);
        if (value != null && value.isArray() && !value.isEmpty() && value.get(0).isNumber()) {
            return value.get(0).asInt();
        }
        if (value != null && value.isNumber()) {
            return value.asInt();
        }
        return null;
    }

    static String many2oneName(JsonNode node, String field) {
        JsonNode value = child(node, field);
        if (value != null && value.isArray() && value.size() > 1) {
            return text(value.get(1));
        }
        return null;
    }

    static String joined(String separator, String... parts) {
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part == null || part.isBlank()) {
                continue;
            }
            if (!out.isEmpty()) {
                out.append(separator);
            }
            out.append(part.strip());
        }
        return out.isEmpty() ? null : out.toString();
    }

    static String lower(String value) {
        return value == null ? null : value.toLowerCase(Locale.ROOT);
    }

    /** The delivery-date keys a shop app commonly writes into note attributes / order meta. */
    static boolean isDeliveryDateKey(String key) {
        if (key == null) {
            return false;
        }
        String normalised = key.strip().toLowerCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
        while (normalised.startsWith("_")) {
            normalised = normalised.substring(1);
        }
        return normalised.equals("delivery_date") || normalised.equals("fecha_entrega")
                || normalised.equals("fecha_de_entrega") || normalised.equals("shipping_date");
    }
}
