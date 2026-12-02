package com.ebim.tms.integration.application;

import java.time.OffsetDateTime;

/**
 * A transport order as a partner reads it back (WAREHOUSE_EXECUTION_V1 7.4): one body of
 * {@code GET /integration/v1/orders/{orderNumber}} and one row of {@code GET /integration/v1/orders}.
 * The frozen wire shape; {@code shared.reference.PublishedOrder} is free to change behind it.
 *
 * @param status an order status name, e.g. {@code CANCELLED}
 * @param cancelledAt when it was cancelled, null otherwise
 */
public record OrderStatusV1(
        String orderNumber,
        String externalSource,
        String externalReference,
        String status,
        OffsetDateTime cancelledAt,
        String cancelReason,
        OffsetDateTime updatedAt,
        /**
         * V95 (ADR-043), additive: on a redelivery order, the original it follows (number and ERP key), the
         * chain and the pending lines it carries - what an {@code ORDER_REDELIVERY_CREATED} webhook points at.
         * Null on every other order.
         */
        RedeliveryV1 redelivery) {

    /** The original a redelivery order follows, and its pending lines. */
    public record RedeliveryV1(String originalOrderNumber, String originalExternalSource,
            String originalExternalReference, String rootOrderNumber, int attempt, String reasonCode,
            java.util.List<LineV1> lines) {
    }

    /** One pending line. */
    public record LineV1(int lineNumber, String materialCode, String materialDescription,
            java.math.BigDecimal quantity, String uom) {
    }
}
