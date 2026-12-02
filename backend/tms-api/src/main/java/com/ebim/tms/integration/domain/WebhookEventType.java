package com.ebim.tms.integration.domain;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * What a webhook subscription may ask to be told about (migration V35). Mirrors
 * {@code ck_webhook_subscription_event_type}.
 *
 * <h2>Why this list is written twice</h2>
 *
 * <p>These are, value for value, {@code planning.domain.ShipmentEventType} - and they are declared
 * again here rather than imported because {@code ModuleBoundaryTest} forbids {@code integration}
 * from naming {@code planning}, and because the two enums answer different questions: that one is
 * what TMS may <em>publish</em>, this one is what a customer may <em>subscribe to</em>. A future
 * event family that TMS publishes for its own internal reasons and does not offer over the wire
 * would appear in one and not the other.
 *
 * <p>Since V61 the list also carries {@link #BUSINESS_EVENTS}, facts that are not about a trip and so
 * have no mirror in {@code ShipmentEventType}.
 *
 * <p>The duplication is not left to good intentions: {@code WebhookEventTypeTest} asserts on every
 * build that the two lists still coincide, so a value added to the outbox and forgotten here fails
 * a test rather than silently delivering nothing to everyone who subscribed.
 */
public enum WebhookEventType {

    /** The plan became a committed shipment. The event most subscriptions exist for. */
    SHIPMENT_CONFIRMED,
    SHIPMENT_READY,
    SHIPMENT_DISPATCHED,
    SHIPMENT_COMPLETED,
    SHIPMENT_CANCELLED,

    /**
     * Reserved, and with no source today: a committed shipment is locked against edits to what it
     * carries, so TMS cannot yet produce a change to publish. Offered in the picker anyway, so a
     * subscription written today keeps working on the day one exists.
     */
    SHIPMENT_CHANGED,

    /** What was handed over at a stop was recorded - the event an ERP raises a credit note from. */
    DELIVERY_RESULT_RECORDED,

    /** The five tender transitions. Their audience is the carrier's system, not the shipper's. */
    TENDER_SENT,
    TENDER_ACCEPTED,
    TENDER_REJECTED,
    TENDER_EXPIRED,
    TENDER_CANCELLED,

    /**
     * A transport order was cancelled in TMS (migration V61, ADR-025 section 4). Not a shipment event:
     * it comes from {@code tms.business_outbox_event}, so it has no {@code ShipmentEventType} mirror.
     * Its audience is the warehouse preparing the order, which raises an alert and decides (D-03).
     */
    ORDER_CANCELLED,

    /**
     * The carrier invoice events (migration V67, ADR-023 section 2), also from the business outbox,
     * with {@code resource.type = "carrier-invoice"}: a person authorised the obligation, it was handed
     * to whoever pays, and the payments reported cover it. Their audience is the ERP and the carrier.
     */
    INVOICE_APPROVED,
    PAYABLE_EXPORTED,
    PAYABLE_PAID,

    /**
     * A redelivery order was created in TMS for a failed or partial delivery (migration V95, ADR-043), from
     * the business outbox with {@code resource.type = "order"} and the NEW order's number as reference.
     * Its audience is the ERP or warehouse that has to prepare the goods again.
     */
    ORDER_REDELIVERY_CREATED;

    /**
     * The values published from {@code tms.business_outbox_event} rather than the shipment outbox -
     * what {@code WebhookEventTypeTest} leaves out of the parity check with {@code ShipmentEventType}.
     */
    public static final Set<WebhookEventType> BUSINESS_EVENTS =
            Set.of(ORDER_CANCELLED, INVOICE_APPROVED, PAYABLE_EXPORTED, PAYABLE_PAID, ORDER_REDELIVERY_CREATED);

    /**
     * The event type behind a published fact's {@code eventType} string, or empty when TMS
     * published something no subscription can name.
     *
     * <p>Empty is a real case rather than a defect to throw on: the fan-out asks this question
     * about every outbox row, and an event family added to {@code planning} before this enum
     * catches up must delay nobody's confirmation. It delivers nothing and the parity test is what
     * complains.
     */
    public static Optional<WebhookEventType> byName(String name) {
        return Arrays.stream(values()).filter(value -> value.name().equals(name)).findFirst();
    }

    /** The vocabulary as an ordered set, for an error message that lists the valid choices. */
    public static Set<String> names() {
        return Arrays.stream(values()).map(Enum::name).collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
