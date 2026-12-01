package com.ebim.tms.notification.domain;

import com.ebim.tms.shared.notification.CustomerNoticeType;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The WhatsApp template pack (V86, ADR-032 addendum): the approved Meta templates TMS ships with, one per
 * customer notice. Their definitions - ready to submit to {@code POST /{waba-id}/message_templates} - live
 * in {@code docs/integrations/whatsapp-templates/}, and {@code WhatsAppTemplatePackTest} keeps the two in
 * step: same names, same number of body variables, the button where this says there is one.
 *
 * <p>A policy whose {@code template_key} names one of these templates is sent with <b>this</b> parameter
 * order, whatever the policy's own text says: Meta fills {@code {{1}}}, {@code {{2}}}... positionally, and
 * an approved template's order cannot follow an editable text. A policy naming any other template keeps
 * the V80 rule (placeholders of its text, in order of first appearance).
 *
 * <p>Every template but «llegó» carries a URL button {@code <public-base-url>/t/{{1}}} whose parameter is
 * the tracking token: the link is then issued even if the policy's text does not use {@code {{enlace}}}.
 */
public final class WhatsAppTemplatePack {

    /**
     * One approved template.
     *
     * @param name the Meta template name, {@code [a-z0-9_]}
     * @param bodyParameters the placeholders that fill {@code {{1}}}, {@code {{2}}}... in that order
     * @param trackingButton whether the template has the dynamic tracking URL button
     */
    public record Template(String name, List<String> bodyParameters, boolean trackingButton) {

        public Template {
            bodyParameters = List.copyOf(bodyParameters);
        }
    }

    private static final Map<CustomerNoticeType, Template> BY_EVENT = new EnumMap<>(CustomerNoticeType.class);

    static {
        BY_EVENT.put(CustomerNoticeType.TRIP_DISPATCHED, new Template("tms_pedido_despachado",
                List.of("cliente", "pedido", "empresa", "eta"), true));
        BY_EVENT.put(CustomerNoticeType.ETA_UPDATED, new Template("tms_nueva_hora_estimada",
                List.of("cliente", "pedido", "eta"), true));
        BY_EVENT.put(CustomerNoticeType.DRIVER_NEARBY, new Template("tms_conductor_cerca",
                List.of("cliente", "transportista", "pedido"), true));
        BY_EVENT.put(CustomerNoticeType.DRIVER_ARRIVED, new Template("tms_conductor_llego",
                List.of("cliente", "transportista", "destino", "pedido"), false));
        BY_EVENT.put(CustomerNoticeType.DELIVERED, new Template("tms_pedido_entregado",
                List.of("cliente", "pedido"), true));
        BY_EVENT.put(CustomerNoticeType.PARTIALLY_DELIVERED, new Template("tms_entrega_parcial",
                List.of("cliente", "pedido", "empresa"), true));
        BY_EVENT.put(CustomerNoticeType.DELIVERY_FAILED, new Template("tms_entrega_fallida",
                List.of("cliente", "pedido", "empresa"), true));
    }

    private WhatsAppTemplatePack() {
    }

    /** The pack's template for an event - every event has one. */
    public static Template forEvent(CustomerNoticeType type) {
        return BY_EVENT.get(type);
    }

    /** The pack template of that name, or empty for a template the deployment created on its own. */
    public static Optional<Template> byName(String name) {
        if (name == null) {
            return Optional.empty();
        }
        return BY_EVENT.values().stream().filter(template -> template.name().equals(name)).findFirst();
    }

    /** Every template, in event order. */
    public static List<Template> all() {
        return Arrays.stream(CustomerNoticeType.values()).map(BY_EVENT::get).toList();
    }
}
