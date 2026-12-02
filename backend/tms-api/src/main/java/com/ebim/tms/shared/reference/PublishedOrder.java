package com.ebim.tms.shared.reference;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * A transport order as the integration API shows it to a partner that reads orders back
 * (WAREHOUSE_EXECUTION_V1 7.4): its key, its status and, when cancelled, when and why.
 *
 * @param status an {@code OrderStatus} name; a string because the enum lives in {@code orders}
 * @param cancelledAt when it was cancelled, or null. A cancelled order cannot be edited again, so its
 *     last update is its cancellation
 */
public record PublishedOrder(
        UUID id,
        String orderNumber,
        String externalSource,
        String externalReference,
        String status,
        OffsetDateTime cancelledAt,
        String cancelReason,
        OffsetDateTime updatedAt,
        /** V95 (ADR-043): set on a redelivery order - what it redelivers and what it carries; null otherwise. */
        Redelivery redelivery) {

    public PublishedOrder(UUID id, String orderNumber, String externalSource, String externalReference, String status,
            OffsetDateTime cancelledAt, String cancelReason, OffsetDateTime updatedAt) {
        this(id, orderNumber, externalSource, externalReference, status, cancelledAt, cancelReason, updatedAt, null);
    }

    /**
     * The original a redelivery order follows, and the pending lines it carries.
     *
     * @param originalOrderNumber the order whose delivery failed or fell short
     * @param originalExternalSource its ERP key, so the ERP finds its own document
     * @param rootOrderNumber the first order of the chain
     * @param attempt the n of {@code <root>-R<n>}
     */
    public record Redelivery(String originalOrderNumber, String originalExternalSource,
            String originalExternalReference, String rootOrderNumber, int attempt, String reasonCode,
            List<Line> lines) {

        public Redelivery {
            lines = List.copyOf(lines);
        }
    }

    /** One pending line of a redelivery order. */
    public record Line(int lineNumber, String materialCode, String materialDescription, BigDecimal quantity,
            String uom) {
    }
}
