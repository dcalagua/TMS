package com.ebim.tms.planning.application.port;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Per-line delivery results (V75). Implemented in {@code infrastructure} over JDBC. */
public interface OrderDeliveryLineQueriesPort {

    /** One delivery line as stored; {@code uom} is the unit snapshotted when it was recorded. */
    record DeliveryLineRow(UUID orderDeliveryId, UUID orderLineId, String uom, BigDecimal quantityAttempted,
            BigDecimal quantityDelivered, BigDecimal quantityRefused, String notes) {
    }

    /** One line result to write; {@code uom} is the line's unit at the moment of the delivery. */
    record DeliveryLineWrite(UUID orderLineId, String uom, BigDecimal quantityAttempted,
            BigDecimal quantityDelivered, BigDecimal quantityRefused, String notes) {
    }

    /** The lines of each delivery in {@code orderDeliveryIds}, one query. A delivery with none is absent. */
    Map<UUID, List<DeliveryLineRow>> linesOf(UUID companyId, Collection<UUID> orderDeliveryIds);

    /**
     * Writes the line results of one delivery (V75), inserting new ones and overwriting the rest.
     * Never deletes: the table grants no DELETE (V45) because what was signed for is corrected, not
     * erased, so a correction sends every line of the order - with zeros where nothing happened.
     */
    void upsert(UUID companyId, UUID orderDeliveryId, UUID orderId, List<DeliveryLineWrite> lines,
            UUID actorId);
}
