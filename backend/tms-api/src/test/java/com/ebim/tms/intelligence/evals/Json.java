package com.ebim.tms.intelligence.evals;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Small, null-safe accessors over the plain {@code Map}/{@code List} trees the datasets are read into.
 * The datasets are hand-written JSON; reading them as plain collections keeps the harness independent of
 * any JSON-tree API.
 */
public final class Json {

    public static final ObjectMapper MAPPER = JsonMapper.builder().build();

    private Json() {
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> map(Object node, String key) {
        Object value = node instanceof Map<?, ?> map ? map.get(key) : null;
        return value instanceof Map<?, ?> found ? (Map<String, Object>) found : Map.of();
    }

    public static boolean has(Object node, String key) {
        return node instanceof Map<?, ?> map && map.containsKey(key) && map.get(key) != null;
    }

    public static List<Object> list(Object node, String key) {
        Object value = node instanceof Map<?, ?> map ? map.get(key) : null;
        return value instanceof List<?> found ? new ArrayList<>(found) : List.of();
    }

    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> maps(Object node, String key) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object item : list(node, key)) {
            if (item instanceof Map<?, ?> map) {
                out.add((Map<String, Object>) map);
            }
        }
        return out;
    }

    public static List<String> strings(Object node, String key) {
        List<String> out = new ArrayList<>();
        for (Object item : list(node, key)) {
            if (item != null) {
                out.add(String.valueOf(item));
            }
        }
        return out;
    }

    public static String str(Object node, String key) {
        Object value = node instanceof Map<?, ?> map ? map.get(key) : null;
        return value == null ? null : String.valueOf(value);
    }

    public static String str(Object node, String key, String fallback) {
        String value = str(node, key);
        return value == null ? fallback : value;
    }

    public static boolean bool(Object node, String key, boolean fallback) {
        Object value = node instanceof Map<?, ?> map ? map.get(key) : null;
        return value instanceof Boolean flag ? flag : value == null ? fallback : Boolean.parseBoolean(value.toString());
    }

    public static Long lng(Object node, String key) {
        Object value = node instanceof Map<?, ?> map ? map.get(key) : null;
        return value instanceof Number number ? number.longValue()
                : value == null ? null : Long.valueOf(value.toString());
    }

    public static Double dbl(Object node, String key) {
        Object value = node instanceof Map<?, ?> map ? map.get(key) : null;
        return value instanceof Number number ? number.doubleValue()
                : value == null ? null : Double.valueOf(value.toString());
    }

    public static BigDecimal dec(Object node, String key) {
        Object value = node instanceof Map<?, ?> map ? map.get(key) : null;
        return value == null ? null : new BigDecimal(value.toString());
    }

    public static String write(Object value) {
        return MAPPER.writeValueAsString(value);
    }

    public static String pretty(Object value) {
        return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(value);
    }

    /** A JSON round trip into plain collections: a view record becomes the map a report can print. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> toMap(Object value) {
        if (value == null) {
            return new LinkedHashMap<>();
        }
        return MAPPER.readValue(MAPPER.writeValueAsString(value), LinkedHashMap.class);
    }
}
