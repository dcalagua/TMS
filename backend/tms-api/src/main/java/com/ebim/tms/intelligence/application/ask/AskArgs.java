package com.ebim.tms.intelligence.application.ask;

import com.ebim.tms.shared.security.CompanyScope;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reads and re-validates a tool's arguments (ADR-035 addendum). The tool schema is strict, so the
 * model's arguments already have the right shape; the <em>bounds</em> are checked here, in Java,
 * because strict schemas do not carry numeric or length limits and because a schema is a promise
 * about the model, not about whoever else could call the endpoint. Also builds the schemas, so a
 * tool's declared bounds and enforced bounds are written next to each other.
 */
final class AskArgs {

    /** The longest span any tool reads: a quarter, like the KPI report ({@code KpiRange.MAX_DAYS}). */
    static final int MAX_RANGE_DAYS = 92;

    /** How far back or ahead a single date may point: two years, enough for "the same month last year". */
    static final int MAX_DAYS_FROM_TODAY = 730;

    private final Map<String, Object> input;

    AskArgs(Map<String, Object> input) {
        this.input = input == null ? Map.of() : input;
    }

    /** A day, {@code YYYY-MM-DD}, or {@code fallback} when absent. */
    LocalDate date(CompanyScope scope, String name, LocalDate fallback) {
        Object value = input.get(name);
        if (value == null || value.toString().isBlank()) {
            return fallback;
        }
        LocalDate date;
        try {
            date = LocalDate.parse(value.toString().trim());
        } catch (DateTimeParseException malformed) {
            throw new AskToolException("'" + name + "' must be a date as YYYY-MM-DD.");
        }
        if (Math.abs(ChronoUnit.DAYS.between(scope.today(), date)) > MAX_DAYS_FROM_TODAY) {
            throw new AskToolException("'" + name + "' must be within " + MAX_DAYS_FROM_TODAY + " days of today ("
                    + scope.today() + ").");
        }
        return date;
    }

    /**
     * A {@code from}/{@code to} span, both inclusive, at most {@link #MAX_RANGE_DAYS} days. Missing
     * ends default to the last {@code defaultDays} days up to the company's today.
     */
    Range range(CompanyScope scope, int defaultDays) {
        LocalDate to = date(scope, "to", null);
        LocalDate from = date(scope, "from", null);
        if (to == null) {
            to = from == null ? scope.today() : from.plusDays(defaultDays - 1L);
        }
        if (from == null) {
            from = to.minusDays(defaultDays - 1L);
        }
        if (to.isBefore(from)) {
            throw new AskToolException("'to' (" + to + ") is before 'from' (" + from + ").");
        }
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        if (days > MAX_RANGE_DAYS) {
            throw new AskToolException("A range may cover at most " + MAX_RANGE_DAYS + " days; " + from + " to " + to
                    + " is " + days + ". Split the question into shorter ranges.");
        }
        return new Range(from, to);
    }

    /** Text, trimmed, or {@code null} when absent; refused outside {@code [min, max]} characters. */
    String text(String name, int min, int max) {
        Object value = input.get(name);
        if (value == null || value.toString().isBlank()) {
            if (min > 0) {
                throw new AskToolException("'" + name + "' is required.");
            }
            return null;
        }
        String text = value.toString().strip();
        if (text.length() < min || text.length() > max) {
            throw new AskToolException("'" + name + "' must have " + min + " to " + max + " characters.");
        }
        return text;
    }

    /** An integer clamped to {@code [min, max]}; {@code fallback} when absent. */
    int integer(String name, int min, int max, int fallback) {
        Object value = input.get(name);
        if (value == null) {
            return fallback;
        }
        long number;
        if (value instanceof Number n) {
            number = n.longValue();
        } else {
            try {
                number = Long.parseLong(value.toString().trim());
            } catch (NumberFormatException malformed) {
                throw new AskToolException("'" + name + "' must be a whole number.");
            }
        }
        return (int) Math.max(min, Math.min(max, number));
    }

    boolean bool(String name, boolean fallback) {
        Object value = input.get(name);
        if (value == null) {
            return fallback;
        }
        return value instanceof Boolean b ? b : Boolean.parseBoolean(value.toString());
    }

    /** One of {@code allowed}, or {@code fallback} when absent. */
    String choice(String name, List<String> allowed, String fallback) {
        Object value = input.get(name);
        if (value == null || value.toString().isBlank()) {
            return fallback;
        }
        String choice = value.toString().trim().toUpperCase(Locale.ROOT);
        if (!allowed.contains(choice)) {
            throw new AskToolException("'" + name + "' must be one of " + allowed + ".");
        }
        return choice;
    }

    record Range(LocalDate from, LocalDate to) {
        int days() {
            return (int) (ChronoUnit.DAYS.between(from, to) + 1);
        }
    }

    // --- schema builders: no numeric/length keywords (strict tool schemas reject them) -------------

    static Map<String, Object> object(Map<String, Object> properties, List<String> required) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("required", required);
        schema.put("additionalProperties", false);
        return schema;
    }

    static Map<String, Object> dateProperty(String description) {
        return Map.of("type", "string", "description", description + " Format YYYY-MM-DD.");
    }

    static Map<String, Object> stringProperty(String description) {
        return Map.of("type", "string", "description", description);
    }

    static Map<String, Object> integerProperty(String description) {
        return Map.of("type", "integer", "description", description);
    }

    static Map<String, Object> booleanProperty(String description) {
        return Map.of("type", "boolean", "description", description);
    }

    static Map<String, Object> enumProperty(String description, List<String> values) {
        return Map.of("type", "string", "enum", values, "description", description);
    }

    /** The from/to pair every ranged tool shares. */
    static Map<String, Object> rangeProperties(String defaultSpan) {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("from", dateProperty("First day, inclusive. Default: " + defaultSpan + "."));
        properties.put("to", dateProperty("Last day, inclusive. Default: today. At most " + MAX_RANGE_DAYS
                + " days after 'from'."));
        return properties;
    }
}
