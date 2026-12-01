package com.ebim.tms.notification.domain;

import com.ebim.tms.shared.notification.CustomerNoticeType;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The MailHub templates of the EMAIL channel (V86, ADR-032 addendum). MailHub holds the layout, the
 * sender and the subject; TMS names the template and passes the variables. One template per event, by
 * convention {@code tms-aviso-<what>}: the deployment creates them in MailHub with these keys.
 *
 * <p>Every template receives the same variables ({@link #VARIABLES}), so one MailHub layout can serve all
 * of them: {@code mensaje} is the policy's own text already rendered - what the office wrote in «Avisos al
 * cliente» - and the rest are its parts, for a template that wants to lay them out itself.
 */
public final class EmailTemplateKeys {

    /** What every email template is given. {@code enlace} is the tracking link, or empty. */
    public static final List<String> VARIABLES = List.of("cliente", "pedido", "referencia", "empresa", "destino",
            "ventana", "eta", "transportista", "placa", "enlace", "mensaje", "evento",
            // V93 (ADR-041): what was collected at the door and the delivery receipt PDF, filled on the
            // delivery notices and empty on the others.
            "monto_cobrado", "cobro", "constancia");

    private static final Map<CustomerNoticeType, String> KEYS = new EnumMap<>(CustomerNoticeType.class);

    static {
        KEYS.put(CustomerNoticeType.TRIP_DISPATCHED, "tms-aviso-despachado");
        KEYS.put(CustomerNoticeType.ETA_UPDATED, "tms-aviso-eta");
        KEYS.put(CustomerNoticeType.DRIVER_NEARBY, "tms-aviso-cerca");
        KEYS.put(CustomerNoticeType.DRIVER_ARRIVED, "tms-aviso-llegada");
        KEYS.put(CustomerNoticeType.DELIVERED, "tms-aviso-entregado");
        KEYS.put(CustomerNoticeType.PARTIALLY_DELIVERED, "tms-aviso-entrega-parcial");
        KEYS.put(CustomerNoticeType.DELIVERY_FAILED, "tms-aviso-no-entregado");
    }

    private EmailTemplateKeys() {
    }

    public static String forEvent(CustomerNoticeType type) {
        return KEYS.get(type);
    }
}
