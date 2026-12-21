package com.ebim.tms.intelligence.application.intake;

import com.ebim.tms.intelligence.application.intake.OrderDraftView.Issue;
import com.ebim.tms.intelligence.application.intake.OrderDraftView.Issue.Severity;
import com.ebim.tms.intelligence.domain.AiConfidence;
import com.ebim.tms.orders.domain.OrderPriority;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Turns what the model read into order drafts: masters resolved by {@link MasterResolver}, values
 * parsed and checked against the same limits the order create request has
 * ({@code OrderRequest}: positive quantity, a unit, a code of at most 64 characters, a window whose
 * start precedes its end). Pure - no Spring, no database, no model - and unit tested as such.
 *
 * <p>These checks are a preview for the reviewer. They are not the authority: the drafts are created
 * through {@code POST /api/v1/orders}, whose own validation and business rules decide.
 */
final class OrderDraftBuilder {

    /** More is not a paste, it is an import: the bulk import takes 500 per file. */
    static final int MAX_DRAFTS = 50;
    static final int MAX_LINES = 100;

    private static final Pattern THOUSANDS_COMMA = Pattern.compile("^\\d{1,3}(,\\d{3})+$");
    private static final Map<String, String> UNIT_WORDS = Map.ofEntries(
            Map.entry("UNIDAD", "UN"), Map.entry("UNIDADES", "UN"), Map.entry("UND", "UN"), Map.entry("UNDS", "UN"),
            Map.entry("U", "UN"), Map.entry("CAJA", "CJ"), Map.entry("CAJAS", "CJ"), Map.entry("CJS", "CJ"),
            Map.entry("KILO", "KG"), Map.entry("KILOS", "KG"), Map.entry("KGS", "KG"), Map.entry("BOLSA", "BOL"),
            Map.entry("BOLSAS", "BOL"), Map.entry("PAQUETE", "PQT"), Map.entry("PAQUETES", "PQT"),
            Map.entry("SACO", "SAC"), Map.entry("SACOS", "SAC"), Map.entry("PALLET", "PAL"),
            Map.entry("PALLETS", "PAL"), Map.entry("PALETA", "PAL"), Map.entry("PALETAS", "PAL"),
            Map.entry("LITRO", "LT"), Map.entry("LITROS", "LT"), Map.entry("TONELADA", "TN"),
            Map.entry("TONELADAS", "TN"), Map.entry("BALDE", "BLD"), Map.entry("BALDES", "BLD"));

    private OrderDraftBuilder() {
    }

    static List<OrderDraftView> build(Extraction extraction, IntakeMasters masters, LocalDate today) {
        List<Extraction.Order> orders = extraction.orders() == null ? List.of()
                : extraction.orders().stream().filter(order -> order != null).limit(MAX_DRAFTS).toList();
        Set<String> originCodes = new HashSet<>();
        Set<String> destinationCodes = new HashSet<>();
        Set<String> materialCodes = new HashSet<>();
        for (Extraction.Order order : orders) {
            addIfPresent(originCodes, order.originCode());
            addIfPresent(destinationCodes, order.destinationCode());
            linesOf(order).forEach(line -> addIfPresent(materialCodes, line.materialCode()));
        }
        MasterResolver resolver = new MasterResolver(masters, originCodes, destinationCodes, materialCodes);

        List<OrderDraftView> drafts = new ArrayList<>();
        for (Extraction.Order order : orders) {
            drafts.add(draft(drafts.size() + 1, order, resolver, today));
        }
        return drafts;
    }

    private static OrderDraftView draft(int index, Extraction.Order order, MasterResolver resolver, LocalDate today) {
        List<Issue> issues = new ArrayList<>();

        MasterMatch origin = resolver.origin(order.originCode(), order.originName());
        if (!origin.isResolved()) {
            issues.add(error("origin", origin.status() == MasterMatch.Status.AMBIGUOUS ? "ORIGIN_AMBIGUOUS"
                    : "ORIGIN_UNKNOWN", origin.query()));
        }
        // A store is often named only as the customer ("pedido de Tottus Megaplaza"): use that.
        String destinationName = MasterResolver.blank(order.destinationName()) ? order.customerName()
                : order.destinationName();
        MasterMatch destination = resolver.destination(order.destinationCode(), destinationName);
        if (!destination.isResolved()) {
            issues.add(error("destination", destination.status() == MasterMatch.Status.AMBIGUOUS
                    ? "DESTINATION_AMBIGUOUS" : "DESTINATION_UNKNOWN", destination.query()));
        }

        LocalDate serviceDate = null;
        if (MasterResolver.blank(order.serviceDate())) {
            issues.add(error("serviceDate", "SERVICE_DATE_MISSING", null));
        } else {
            try {
                serviceDate = LocalDate.parse(order.serviceDate().strip());
                if (serviceDate.isBefore(today)) {
                    issues.add(warning("serviceDate", "SERVICE_DATE_PAST", serviceDate.toString()));
                }
            } catch (DateTimeParseException unreadable) {
                issues.add(error("serviceDate", "SERVICE_DATE_INVALID", order.serviceDate()));
            }
        }

        OrderPriority priority = OrderPriority.NORMAL;
        if (!MasterResolver.blank(order.priority())) {
            try {
                priority = OrderPriority.valueOf(order.priority().strip().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException unknown) {
                issues.add(warning("priority", "PRIORITY_INVALID", order.priority()));
            }
        }

        LocalTime windowStart = time(order.windowStart(), "windowStart", issues);
        LocalTime windowEnd = time(order.windowEnd(), "windowEnd", issues);
        if ((windowStart == null) != (windowEnd == null)) {
            issues.add(error("window", "WINDOW_INCOMPLETE", null));
        } else if (windowStart != null && !windowStart.isBefore(windowEnd)) {
            issues.add(error("window", "WINDOW_INVERTED", windowStart + "-" + windowEnd));
        }

        BigDecimal declaredWeight = amount(order.declaredWeightKg(), "declaredWeightKg", false, issues);
        BigDecimal declaredPallets = amount(order.declaredPallets(), "declaredPallets", false, issues);

        List<OrderDraftView.Line> lines = new ArrayList<>();
        for (Extraction.Line line : linesOf(order).stream().limit(MAX_LINES).toList()) {
            lines.add(line(lines.size() + 1, line, resolver, issues));
        }
        if (lines.isEmpty() && declaredWeight == null && declaredPallets == null) {
            issues.add(warning("lines", "NO_LINES", null));
        }

        Map<String, AiConfidence> confidence = confidence(order.confidence());
        boolean ready = origin.isResolved() && destination.isResolved()
                && issues.stream().noneMatch(issue -> issue.severity() == Severity.ERROR);
        return new OrderDraftView(index, origin, destination, trimTo(order.customerName(), 200),
                trimTo(order.customerReference(), 100), serviceDate, priority, windowStart, windowEnd, declaredWeight,
                declaredPallets, lines, confidence, issues, trimTo(order.sourceExcerpt(), 500), ready);
    }

    private static OrderDraftView.Line line(int number, Extraction.Line line, MasterResolver resolver,
            List<Issue> issues) {
        String prefix = "lines[" + (number - 1) + "]";
        MasterMatch material = resolver.material(line.materialCode(), line.materialDescription());
        String code = material.isResolved() ? material.code() : trimTo(line.materialCode(), 64);
        String description = MasterResolver.blank(line.materialDescription())
                ? (material.isResolved() ? material.name() : code) : trimTo(line.materialDescription().strip(), 200);
        if (MasterResolver.blank(code)) {
            issues.add(error(prefix + ".materialCode", "MATERIAL_CODE_MISSING", line.materialDescription()));
        } else if (!material.isResolved()) {
            issues.add(warning(prefix + ".material", material.status() == MasterMatch.Status.AMBIGUOUS
                    ? "MATERIAL_AMBIGUOUS" : "MATERIAL_NOT_IN_MASTER", code));
        }

        BigDecimal quantity = amount(line.quantity(), prefix + ".quantity", true, issues);
        if (quantity == null && MasterResolver.blank(line.quantity())) {
            issues.add(error(prefix + ".quantity", "QUANTITY_MISSING", null));
        }
        String uom = unit(line.uom());
        if (uom == null) {
            issues.add(error(prefix + ".uom", "UOM_MISSING", null));
        }
        return new OrderDraftView.Line(number, material, code, description, quantity, uom,
                confidenceOf(line.confidence()));
    }

    /** A decimal as a person writes it: "1,5", "1.500,25", "2 500". Comma alone is decimal unless it groups thousands. */
    static BigDecimal parseAmount(String raw) {
        if (MasterResolver.blank(raw)) {
            return null;
        }
        String value = raw.strip().replace(" ", "").replace("\u00a0", "");
        int lastComma = value.lastIndexOf(',');
        int lastDot = value.lastIndexOf('.');
        if (lastComma >= 0 && lastDot >= 0) {
            value = lastComma > lastDot ? value.replace(".", "").replace(',', '.') : value.replace(",", "");
        } else if (lastComma >= 0) {
            value = THOUSANDS_COMMA.matcher(value).matches() ? value.replace(",", "") : value.replace(',', '.');
        }
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException unreadable) {
            throw new IllegalArgumentException(raw);
        }
    }

    private static BigDecimal amount(String raw, String field, boolean strictlyPositive, List<Issue> issues) {
        BigDecimal value;
        try {
            value = parseAmount(raw);
        } catch (IllegalArgumentException unreadable) {
            issues.add(error(field, "AMOUNT_INVALID", raw));
            return null;
        }
        if (value == null) {
            return null;
        }
        if (strictlyPositive ? value.signum() <= 0 : value.signum() < 0) {
            issues.add(error(field, strictlyPositive ? "AMOUNT_NOT_POSITIVE" : "AMOUNT_NEGATIVE", raw));
            return null;
        }
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }

    private static LocalTime time(String raw, String field, List<Issue> issues) {
        if (MasterResolver.blank(raw)) {
            return null;
        }
        String value = raw.strip();
        if (value.matches("^\\d:\\d{2}$")) {
            value = "0" + value;
        }
        try {
            return LocalTime.parse(value.length() > 5 ? value.substring(0, 5) : value);
        } catch (DateTimeParseException unreadable) {
            issues.add(error(field, "TIME_INVALID", raw));
            return null;
        }
    }

    /** Upper case, Spanish words mapped to their usual codes, at most 16 characters. */
    static String unit(String raw) {
        if (MasterResolver.blank(raw)) {
            return null;
        }
        String value = raw.strip().toUpperCase(Locale.ROOT).replace(".", "");
        value = UNIT_WORDS.getOrDefault(value, value);
        return value.length() > 16 ? value.substring(0, 16) : value;
    }

    private static Map<String, AiConfidence> confidence(Extraction.Confidence confidence) {
        Map<String, AiConfidence> values = new LinkedHashMap<>();
        Extraction.Confidence given = confidence == null ? new Extraction.Confidence(null, null, null, null, null, null)
                : confidence;
        values.put("origin", confidenceOf(given.origin()));
        values.put("destination", confidenceOf(given.destination()));
        values.put("customer", confidenceOf(given.customer()));
        values.put("serviceDate", confidenceOf(given.serviceDate()));
        values.put("window", confidenceOf(given.window()));
        values.put("lines", confidenceOf(given.lines()));
        return values;
    }

    private static List<Extraction.Line> linesOf(Extraction.Order order) {
        return order.lines() == null ? List.of() : order.lines().stream().filter(line -> line != null).toList();
    }

    /** The model's word for its certainty; anything but HIGH, MEDIUM or LOW reads as LOW. */
    private static AiConfidence confidenceOf(String value) {
        String upper = value == null ? "" : value.strip().toUpperCase(Locale.ROOT);
        return Extraction.CONFIDENCE.contains(upper) ? AiConfidence.valueOf(upper) : AiConfidence.LOW;
    }

    private static String trimTo(String value, int max) {
        if (MasterResolver.blank(value)) {
            return null;
        }
        String stripped = value.strip();
        return stripped.length() > max ? stripped.substring(0, max) : stripped;
    }

    private static void addIfPresent(Set<String> codes, String code) {
        if (!MasterResolver.blank(code)) {
            codes.add(code.strip());
        }
    }

    private static Issue error(String field, String code, String detail) {
        return new Issue(field, Severity.ERROR, code, detail);
    }

    private static Issue warning(String field, String code, String detail) {
        return new Issue(field, Severity.WARNING, code, detail);
    }
}
