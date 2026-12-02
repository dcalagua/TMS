package com.ebim.tms.shared.reference;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * What planning knows about how orders actually ended, asked by whoever is showing an order.
 *
 * <p>The direction is the point. Orders must not read {@code tms.order_delivery}: that table
 * belongs to planning, which owns what a delivery result means and when one may still be
 * corrected. So orders asks a question and planning answers it, exactly as planning asks orders
 * for a {@link PlannableOrder} rather than reading {@code tms.transport_order} itself.
 *
 * <p>Batch by construction, never one call per row. An order list is a page of fifty and the
 * fulfilment column is on every one of them; a per-order port would be an N+1 the first time
 * somebody used it, which is the same discipline {@code CarrierLookupPort.findAllInCompany}
 * exists for.
 */
public interface OrderFulfillmentPort {

    /**
     * The fulfilment state of each requested order, scoped to one company.
     *
     * <p>Every requested id is present in the answer: an order with nothing recorded against it
     * comes back {@link OrderFulfillmentStatus#PENDING} rather than missing, so no caller has to
     * decide what a null means. Ids belonging to another company are simply not found, and so are
     * also {@code PENDING} - this port never becomes a way to discover that an order exists
     * elsewhere.
     */
    Map<UUID, OrderFulfillmentStatus> fulfillmentOf(Collection<UUID> orderIds, UUID companyId);

    /**
     * Whether any delivery of this order recorded a result per order line (V75): what was
     * delivered and refused of each product. Such an order keeps its lines - the delivery rows point
     * at them, and what a customer signed for cannot be re-described afterwards - so a reopened order
     * may change its header but not its goods.
     *
     * <p>Default false, so a test double written as a lambda for {@link #fulfillmentOf} keeps
     * compiling; the one production implementation answers it.
     */
    default boolean hasLineResults(UUID orderId, UUID companyId) {
        return false;
    }

    /**
     * What every delivery of this order handed over, per order line (V75 line results, summed over all
     * attempts) - what «Reeditar» (V95, ADR-043) subtracts from the ordered quantity to find what is still
     * owed. Default {@link DeliveredLines#NONE}, for the same reason as {@link #hasLineResults}.
     */
    default DeliveredLines deliveredByLine(UUID orderId, UUID companyId) {
        return DeliveredLines.NONE;
    }

    /**
     * @param deliveredByLine the quantity delivered per order line id, in the line's unit; a line with no
     *     result is absent
     * @param anyDelivery whether any delivery row exists for the order at all
     * @param handedOverWithoutLines whether some delivery handed goods over (delivered or partial) without
     *     saying which products - then what is still owed per product cannot be known
     */
    record DeliveredLines(Map<UUID, java.math.BigDecimal> deliveredByLine, boolean anyDelivery,
            boolean handedOverWithoutLines) {

        public static final DeliveredLines NONE = new DeliveredLines(Map.of(), false, false);

        public DeliveredLines {
            deliveredByLine = Map.copyOf(deliveredByLine);
        }
    }
}
