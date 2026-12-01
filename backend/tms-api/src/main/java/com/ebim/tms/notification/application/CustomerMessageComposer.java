package com.ebim.tms.notification.application;

import com.ebim.tms.notification.domain.CustomerMessageTemplates;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Turns the facts of one message into the values of its placeholders (V80, ADR-032 decision 5). Pure:
 * the worker gathers the facts, this decides the Spanish words for them.
 */
public final class CustomerMessageComposer {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM");

    private CustomerMessageComposer() {
    }

    /** What a message is about, gathered by the worker. Any field may be null. */
    public record Facts(String customerFirstName, String customerName, String orderNumber, String reference,
            String companyName, String destinationName, String carrierName, String plate,
            OffsetDateTime windowFrom, OffsetDateTime windowTo, OffsetDateTime etaAt) {
    }

    /** Every placeholder's value except the link, which only the send knows. */
    public static Map<String, String> values(Facts facts, ZoneId zone, LocalDate today) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("cliente", firstNonBlank(facts.customerFirstName(), facts.customerName(), facts.destinationName()));
        values.put("pedido", facts.orderNumber());
        values.put("referencia", firstNonBlank(facts.reference(), facts.orderNumber()));
        values.put("empresa", facts.companyName());
        values.put("destino", facts.destinationName());
        values.put("eta", eta(facts.windowFrom(), facts.windowTo(), facts.etaAt(), zone, today));
        values.put("transportista", firstNonBlank(facts.carrierName(), "nuestro transportista"));
        values.put("placa", facts.plate());
        values.put(CustomerMessageTemplates.LINK, null);
        values.put(CustomerMessageTemplates.AMOUNT_COLLECTED, null);
        values.put(CustomerMessageTemplates.COLLECTION_SENTENCE, null);
        values.put(CustomerMessageTemplates.RECEIPT_LINK, null);
        return values;
    }

    /**
     * The arrival in words, in the company's zone: «hoy entre las 14:00 y las 15:00», «mañana hacia las
     * 09:30», «el 03/12 entre las 08:00 y las 12:00». Without a window or an estimate, «durante el día» -
     * never an invented time (ADR-029 T5).
     */
    public static String eta(OffsetDateTime from, OffsetDateTime to, OffsetDateTime estimate, ZoneId zone,
            LocalDate today) {
        if (from != null && to != null) {
            var localFrom = from.atZoneSameInstant(zone);
            var localTo = to.atZoneSameInstant(zone);
            return day(localFrom.toLocalDate(), today) + " entre las " + TIME.format(localFrom) + " y las "
                    + TIME.format(localTo);
        }
        if (estimate != null) {
            var local = estimate.atZoneSameInstant(zone);
            return day(local.toLocalDate(), today) + " hacia las " + TIME.format(local);
        }
        return "durante el día";
    }

    /**
     * The service window alone, for an email that lays it out on its own (V86): «hoy de 14:00 a 15:00».
     * Null without both ends - the caller then falls back to {@link #eta}.
     */
    public static String window(OffsetDateTime from, OffsetDateTime to, ZoneId zone, LocalDate today) {
        if (from == null || to == null) {
            return null;
        }
        var localFrom = from.atZoneSameInstant(zone);
        var localTo = to.atZoneSameInstant(zone);
        return day(localFrom.toLocalDate(), today) + " de " + TIME.format(localFrom) + " a " + TIME.format(localTo);
    }

    private static String day(LocalDate date, LocalDate today) {
        if (date.equals(today)) {
            return "hoy";
        }
        if (date.equals(today.plusDays(1))) {
            return "mañana";
        }
        return "el " + DAY.format(date);
    }

    /**
     * What the customer paid at the door, in one sentence (V93, ADR-041): «Pagaste S/ 150.00 en efectivo.»,
     * «Pagaste S/ 150.00 (Efectivo, Yape/Plin).», and «Quedan S/ 50.00 a crédito.» when something was left
     * on account. Null when nothing was collected - the placeholder then renders as nothing.
     */
    public static String collectionSentence(String currency, java.math.BigDecimal paid, java.math.BigDecimal onCredit,
            java.util.List<com.ebim.tms.shared.reference.CashPaymentMethod> methods) {
        StringBuilder sentence = new StringBuilder();
        java.util.List<com.ebim.tms.shared.reference.CashPaymentMethod> money = methods == null ? java.util.List.of()
                : methods.stream().filter(com.ebim.tms.shared.reference.CashPaymentMethod::isMoney).toList();
        if (paid != null && paid.signum() > 0) {
            sentence.append("Pagaste ").append(com.ebim.tms.shared.notification.CustomerDisclosure.money(currency, paid));
            if (money.size() == 1) {
                sentence.append(switch (money.get(0)) {
                    case CASH -> " en efectivo";
                    case TRANSFER -> " por transferencia";
                    case YAPE_PLIN -> " con Yape/Plin";
                    case CHECK -> " con cheque";
                    case CREDIT -> "";
                });
            } else if (money.size() > 1) {
                sentence.append(" (").append(String.join(", ", money.stream()
                        .map(com.ebim.tms.shared.reference.CashPaymentMethod::label).toList())).append(')');
            }
            sentence.append('.');
        }
        if (onCredit != null && onCredit.signum() > 0) {
            if (!sentence.isEmpty()) {
                sentence.append(' ');
            }
            sentence.append("Quedan ").append(com.ebim.tms.shared.notification.CustomerDisclosure.money(currency, onCredit))
                    .append(" a crédito.");
        }
        return sentence.isEmpty() ? null : sentence.toString();
    }

    /** The first word of a contact's name - «Hola María», not «Hola María Fernanda Quispe Huamán». */
    public static String firstName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return null;
        }
        String first = fullName.trim().split("\\s+")[0];
        return first.length() > 40 ? first.substring(0, 40) : first;
    }

    private static String firstNonBlank(String... candidates) {
        for (String candidate : candidates) {
            if (candidate != null && !candidate.isBlank()) {
                return candidate.trim();
            }
        }
        return null;
    }
}
