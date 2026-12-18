package com.ebim.tms.tracking.application;

import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.tracking.application.port.GpsProviderClient.Fix;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Where the fields are in a GPS vendor's own push document (V85, {@code GPS_PROVIDERS_V1.md} section 3).
 *
 * <p>Without a mapping a push is TMS's normalised document: {@code {"positions":[{"deviceId",
 * "recordedAt","latitude","longitude","speedKph","headingDegrees"}]}} (or a bare array of those, or one
 * of them alone). A vendor that cannot change its format gets a mapping instead: simple dotted paths,
 * {@code "unit.imei"}, {@code "gps.lat"}, {@code "events"}, with a numeric segment indexing an array.
 * Deliberately not JSONPath - no filters, no wildcards, nothing to evaluate - because the mapping is
 * typed on a screen and run on every push.
 */
public record GpsFieldMapping(String itemsPath, String deviceId, String latitude, String longitude,
        String recordedAt, String speedKph, String headingDegrees, String timeFormat, String speedUnit) {

    public static final Set<String> KEYS = Set.of("itemsPath", "deviceId", "latitude", "longitude", "recordedAt",
            "speedKph", "headingDegrees", "timeFormat", "speedUnit");
    public static final Set<String> TIME_FORMATS = Set.of("AUTO", "ISO8601", "EPOCH_SECONDS", "EPOCH_MILLIS");
    public static final Set<String> SPEED_UNITS = Set.of("KPH", "MPS", "KNOTS", "MPH");

    private static final Pattern PATH = Pattern.compile("^[A-Za-z0-9_$@-]+(\\.[A-Za-z0-9_$@-]+){0,9}$");
    private static final BigDecimal MPS = new BigDecimal("3.6");
    private static final BigDecimal KNOTS = new BigDecimal("1.852");
    private static final BigDecimal MPH = new BigDecimal("1.609344");
    /** Below this an epoch number is seconds, above it milliseconds (in AUTO). Year 2286 in seconds. */
    private static final long EPOCH_MILLIS_THRESHOLD = 10_000_000_000L;

    public static final GpsFieldMapping NORMALISED = new GpsFieldMapping(null, "deviceId", "latitude", "longitude",
            "recordedAt", "speedKph", "headingDegrees", "AUTO", "KPH");

    /** Validates and completes an administrator's mapping; absent keys take the normalised names. */
    public static GpsFieldMapping of(Map<String, String> raw) {
        if (raw == null || raw.isEmpty()) {
            return NORMALISED;
        }
        for (String key : raw.keySet()) {
            if (!KEYS.contains(key)) {
                throw new InvalidRequestException("Unknown field mapping key '" + key + "'. Allowed: " + KEYS + ".");
            }
        }
        String timeFormat = upper(raw.get("timeFormat"), "AUTO");
        if (!TIME_FORMATS.contains(timeFormat)) {
            throw new InvalidRequestException("timeFormat must be one of " + TIME_FORMATS + ".");
        }
        String speedUnit = upper(raw.get("speedUnit"), "KPH");
        if (!SPEED_UNITS.contains(speedUnit)) {
            throw new InvalidRequestException("speedUnit must be one of " + SPEED_UNITS + ".");
        }
        return new GpsFieldMapping(path(raw, "itemsPath", null), path(raw, "deviceId", "deviceId"),
                path(raw, "latitude", "latitude"), path(raw, "longitude", "longitude"),
                path(raw, "recordedAt", "recordedAt"), path(raw, "speedKph", "speedKph"),
                path(raw, "headingDegrees", "headingDegrees"), timeFormat, speedUnit);
    }

    /** Reads a stored mapping (JSON object of strings); a broken one falls back to the normalised. */
    public static GpsFieldMapping fromJson(String stored, ObjectMapper json) {
        if (stored == null || stored.isBlank()) {
            return NORMALISED;
        }
        try {
            JsonNode node = json.readTree(stored);
            Map<String, String> raw = new LinkedHashMap<>();
            node.properties().forEach(entry -> raw.put(entry.getKey(), entry.getValue().asString()));
            return of(raw);
        } catch (JacksonException | InvalidRequestException broken) {
            return NORMALISED;
        }
    }

    public Map<String, String> toMap() {
        Map<String, String> map = new LinkedHashMap<>();
        if (itemsPath != null) {
            map.put("itemsPath", itemsPath);
        }
        map.put("deviceId", deviceId);
        map.put("latitude", latitude);
        map.put("longitude", longitude);
        map.put("recordedAt", recordedAt);
        map.put("speedKph", speedKph);
        map.put("headingDegrees", headingDegrees);
        map.put("timeFormat", timeFormat);
        map.put("speedUnit", speedUnit);
        return map;
    }

    /** One push, parsed: the fixes, which item each came from, and what could not be read. */
    public record Parsed(List<Fix> fixes, List<Integer> itemIndexes, int items, List<GpsRelayResult.ItemError> errors) {
    }

    /**
     * @throws InvalidRequestException when the body is not JSON, has no items where the mapping says, or
     *     carries more than {@code maxItems}
     */
    public Parsed parse(byte[] body, ObjectMapper json, int maxItems) {
        JsonNode root;
        try {
            root = json.readTree(body);
        } catch (JacksonException malformed) {
            throw new InvalidRequestException("The body is not valid JSON.");
        }
        JsonNode items = items(root);
        if (items.size() > maxItems) {
            throw new InvalidRequestException("At most " + maxItems + " positions per request.");
        }
        List<Fix> fixes = new ArrayList<>();
        List<Integer> indexes = new ArrayList<>();
        List<GpsRelayResult.ItemError> errors = new ArrayList<>();
        for (int index = 0; index < items.size(); index++) {
            JsonNode item = items.get(index);
            String device = text(at(item, deviceId));
            BigDecimal lat = number(at(item, latitude));
            BigDecimal lon = number(at(item, longitude));
            OffsetDateTime when = time(at(item, recordedAt));
            String problem = device == null ? "device id missing at '" + deviceId + "'"
                    : lat == null || lon == null ? "latitude/longitude missing at '" + latitude + "'/'" + longitude + "'"
                    : when == null ? "time missing or unreadable at '" + recordedAt + "' (" + timeFormat + ")"
                    : null;
            if (problem != null) {
                if (errors.size() < 20) {
                    errors.add(new GpsRelayResult.ItemError(index, problem));
                }
                continue;
            }
            fixes.add(new Fix(device, when, lat, lon, kph(number(at(item, speedKph))), number(at(item, headingDegrees))));
            indexes.add(index);
        }
        return new Parsed(fixes, indexes, items.size(), errors);
    }

    private JsonNode items(JsonNode root) {
        if (itemsPath != null) {
            JsonNode located = at(root, itemsPath);
            if (located == null || !located.isArray()) {
                throw new InvalidRequestException("No array of positions at '" + itemsPath + "'.");
            }
            return located;
        }
        if (root.isArray()) {
            return root;
        }
        JsonNode positions = root.path("positions");
        if (positions.isArray()) {
            return positions;
        }
        if (root.isObject()) {
            return JsonNodeList.of(root);
        }
        throw new InvalidRequestException("The body must be a position, an array of positions or "
                + "{\"positions\": [...]}.");
    }

    static JsonNode at(JsonNode node, String path) {
        if (path == null || node == null) {
            return null;
        }
        JsonNode current = node;
        for (String segment : path.split("\\.")) {
            if (current.isArray() && segment.chars().allMatch(Character::isDigit)) {
                current = current.path(Integer.parseInt(segment));
            } else {
                current = current.path(segment);
            }
            if (current.isMissingNode() || current.isNull()) {
                return null;
            }
        }
        return current;
    }

    private OffsetDateTime time(JsonNode node) {
        if (node == null) {
            return null;
        }
        try {
            if (node.isNumber() || (node.isString() && node.asString().trim().matches("^\\d{9,14}$"))) {
                long value = node.isNumber() ? node.asLong() : Long.parseLong(node.asString().trim());
                boolean millis = switch (timeFormat) {
                    case "EPOCH_MILLIS" -> true;
                    case "EPOCH_SECONDS" -> false;
                    case "ISO8601" -> throw new DateTimeParseException("number", String.valueOf(value), 0);
                    default -> value > EPOCH_MILLIS_THRESHOLD;
                };
                Instant instant = millis ? Instant.ofEpochMilli(value) : Instant.ofEpochSecond(value);
                return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
            }
            String text = node.asString().trim();
            if ("EPOCH_SECONDS".equals(timeFormat) || "EPOCH_MILLIS".equals(timeFormat)) {
                return null;
            }
            try {
                return OffsetDateTime.parse(text);
            } catch (DateTimeParseException noOffset) {
                // "2026-11-30 10:15:00" without a zone is read as UTC, which is what vendors that omit
                // the zone overwhelmingly mean; the docs ask for an offset.
                return java.time.LocalDateTime.parse(text.replace(' ', 'T')).atOffset(ZoneOffset.UTC);
            }
        } catch (NumberFormatException | java.time.DateTimeException unreadable) {
            return null;
        }
    }

    private BigDecimal kph(BigDecimal value) {
        if (value == null) {
            return null;
        }
        BigDecimal converted = switch (speedUnit) {
            case "MPS" -> value.multiply(MPS);
            case "KNOTS" -> value.multiply(KNOTS);
            case "MPH" -> value.multiply(MPH);
            default -> value;
        };
        return converted.setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal number(JsonNode node) {
        if (node == null) {
            return null;
        }
        if (node.isNumber()) {
            return node.decimalValue();
        }
        if (node.isString()) {
            try {
                return new BigDecimal(node.asString().trim());
            } catch (NumberFormatException notANumber) {
                return null;
            }
        }
        return null;
    }

    private static String text(JsonNode node) {
        if (node == null || node.isObject() || node.isArray()) {
            return null;
        }
        String value = node.asString();
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String path(Map<String, String> raw, String key, String fallback) {
        String value = raw.get(key);
        if (value == null || value.isBlank()) {
            return fallback;
        }
        String trimmed = value.trim();
        if (trimmed.length() > 100 || !PATH.matcher(trimmed).matches()) {
            throw new InvalidRequestException("Field mapping '" + key + "' must be a dotted path such as "
                    + "'gps.lat' (letters, digits, '_', '-', at most 10 segments).");
        }
        return trimmed;
    }

    private static String upper(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim().toUpperCase(Locale.ROOT);
    }

    /** A one-element array view of a single object, so the loop above has one shape. */
    private static final class JsonNodeList {
        static JsonNode of(JsonNode single) {
            return tools.jackson.databind.node.JsonNodeFactory.instance.arrayNode().add(single);
        }
    }
}
