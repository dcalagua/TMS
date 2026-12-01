package com.ebim.tms.notification.domain;

import com.ebim.tms.shared.notification.CustomerNoticeType;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The words of a customer notification (V80, ADR-032 decision 5): the built-in Spanish templates, the
 * placeholder catalogue, and the renderer. Pure and static - a template is a sentence the business owner
 * edits, and every rule about it is a unit test.
 *
 * <p>Placeholders are {@code {{name}}}, lower case. An unknown one is refused when the policy is saved,
 * so a typo never reaches a customer as a literal {@code {{pedidp}}}. A known one with no value renders
 * as nothing, and the doubled space it leaves is collapsed.
 */
public final class CustomerMessageTemplates {

    public static final int MAX_BODY_LENGTH = 1000;

    /** The tracking link. Rendered only at send time; the stored body keeps it literal (ADR-029 T2). */
    public static final String LINK = "enlace";

    /** The text the history shows where the link was. */
    public static final String LINK_REDACTED = "[enlace de seguimiento]";

    /**
     * The delivery receipt PDF (V93, ADR-041): the tracking link followed by {@code /constancia}, so it is
     * issued and redacted exactly like {@link #LINK}.
     */
    public static final String RECEIPT_LINK = "constancia";

    /** The text the history shows where the receipt link was. */
    public static final String RECEIPT_LINK_REDACTED = "[constancia de entrega]";

    /** What was collected at the door, as a figure («S/ 150.00»), and as a sentence (ADR-041). */
    public static final String AMOUNT_COLLECTED = "monto_cobrado";
    public static final String COLLECTION_SENTENCE = "cobro";

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([a-zA-Z_]+)\\s*}}");

    /** Every placeholder a template may use, with the sample the settings screen previews it with. */
    public static final Map<String, String> PLACEHOLDERS;

    static {
        Map<String, String> placeholders = new LinkedHashMap<>();
        placeholders.put("cliente", "María");
        placeholders.put("pedido", "TO-000123");
        placeholders.put("referencia", "PED-4587");
        placeholders.put("empresa", "Distribuidora Andina");
        placeholders.put("destino", "Tienda Miraflores");
        placeholders.put("eta", "hoy entre las 14:00 y las 15:00");
        placeholders.put("transportista", "Transportes Rápidos");
        placeholders.put("placa", "•••-123");
        placeholders.put(LINK, "https://tms.example/t/AbC123");
        placeholders.put(AMOUNT_COLLECTED, "S/ 150.00");
        placeholders.put(COLLECTION_SENTENCE, "Pagaste S/ 150.00 en efectivo.");
        placeholders.put(RECEIPT_LINK, "https://tms.example/t/AbC123/constancia");
        PLACEHOLDERS = java.util.Collections.unmodifiableMap(placeholders);
    }

    private static final Map<CustomerNoticeType, String> DEFAULTS = new EnumMap<>(CustomerNoticeType.class);

    static {
        DEFAULTS.put(CustomerNoticeType.TRIP_DISPATCHED,
                "Hola {{cliente}} 👋 Tu pedido {{pedido}} de {{empresa}} ya salió y va en camino. "
                        + "Llegada estimada: {{eta}}. Síguelo aquí: {{enlace}}");
        DEFAULTS.put(CustomerNoticeType.ETA_UPDATED,
                "Hola {{cliente}}, actualizamos la llegada de tu pedido {{pedido}}: ahora llega {{eta}}. "
                        + "Síguelo aquí: {{enlace}}");
        DEFAULTS.put(CustomerNoticeType.DRIVER_NEARBY,
                "Hola {{cliente}} 🚚 El conductor de {{transportista}} está cerca: tu pedido {{pedido}} es la "
                        + "siguiente entrega. Síguelo aquí: {{enlace}}");
        DEFAULTS.put(CustomerNoticeType.DRIVER_ARRIVED,
                "Hola {{cliente}}, el vehículo {{placa}} de {{transportista}} llegó a {{destino}} con tu pedido "
                        + "{{pedido}}.");
        DEFAULTS.put(CustomerNoticeType.DELIVERED,
                "¡Listo, {{cliente}}! Tu pedido {{pedido}} fue entregado ✅ {{cobro}} ¿Cómo lo hicimos? "
                        + "Califícanos en 10 segundos: {{enlace}}");
        DEFAULTS.put(CustomerNoticeType.PARTIALLY_DELIVERED,
                "Hola {{cliente}}, tu pedido {{pedido}} se entregó de forma parcial. {{empresa}} te contactará "
                        + "por lo pendiente. Cuéntanos cómo te fue: {{enlace}}");
        DEFAULTS.put(CustomerNoticeType.DELIVERY_FAILED,
                "Hola {{cliente}}, hoy no pudimos entregar tu pedido {{pedido}}. {{empresa}} te contactará para "
                        + "coordinar una nueva visita. Detalle: {{enlace}}");
    }

    private CustomerMessageTemplates() {
    }

    /** The built-in Spanish text of an event, shown until the company writes its own. */
    public static String defaultBody(CustomerNoticeType type) {
        return DEFAULTS.get(type);
    }

    /** The ETA threshold a policy without one uses, in minutes. */
    public static final int DEFAULT_ETA_THRESHOLD_MINUTES = 30;

    /** The placeholder names in a template, in order of first appearance. */
    public static List<String> placeholdersIn(String template) {
        Set<String> names = new LinkedHashSet<>();
        if (template != null) {
            Matcher matcher = PLACEHOLDER.matcher(template);
            while (matcher.find()) {
                names.add(matcher.group(1).toLowerCase(java.util.Locale.ROOT));
            }
        }
        return new ArrayList<>(names);
    }

    /** The placeholders a template uses that do not exist. Empty for a valid template. */
    public static List<String> unknownPlaceholders(String template) {
        return placeholdersIn(template).stream().filter(name -> !PLACEHOLDERS.containsKey(name)).toList();
    }

    /**
     * The template with every known placeholder replaced by its value (absent or null = empty), surrounding
     * whitespace collapsed. Unknown placeholders are left as written - they cannot be saved, see
     * {@link #unknownPlaceholders}.
     */
    public static String render(String template, Map<String, String> values) {
        if (template == null) {
            return "";
        }
        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String name = matcher.group(1).toLowerCase(java.util.Locale.ROOT);
            String replacement;
            if (!PLACEHOLDERS.containsKey(name)) {
                replacement = matcher.group();
            } else {
                String value = values.get(name);
                replacement = value == null ? "" : value;
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(out);
        return tidy(out.toString());
    }

    /** The text the history shows: the template rendered with the link replaced by a label. */
    public static String redactedBody(String template, Map<String, String> values) {
        Map<String, String> withoutLink = new LinkedHashMap<>(values);
        withoutLink.put(LINK, LINK_REDACTED);
        withoutLink.put(RECEIPT_LINK, RECEIPT_LINK_REDACTED);
        return render(template, withoutLink);
    }

    /** Collapses the runs of spaces an empty placeholder leaves, and a space before punctuation. */
    static String tidy(String text) {
        return text.replaceAll("[ \\t]{2,}", " ")
                .replaceAll(" ([,.;:!?])", "$1")
                .strip();
    }
}
