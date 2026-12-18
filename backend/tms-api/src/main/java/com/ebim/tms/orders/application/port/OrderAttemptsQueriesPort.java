package com.ebim.tms.orders.application.port;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * What an order's attempts are read from: its reschedules and its redelivery chain (V95). Implemented in
 * {@code infrastructure} over JDBC.
 */
public interface OrderAttemptsQueriesPort {

    /** How many times an order was rescheduled, and the last time. */
    record RescheduleRow(UUID orderId, int count, LocalDate fromServiceDate, LocalDate toServiceDate,
            String reasonCode, OffsetDateTime createdAt) {
    }

    /** An order of the chain: its id, number, status and the order it redelivers. */
    record ChainRow(UUID id, String orderNumber, String status, UUID redeliveryOfOrderId) {
    }

    Map<UUID, RescheduleRow> reschedules(UUID companyId, Collection<UUID> orderIds);

    /** The orders with these ids (the parents a page of redeliveries points at). */
    Map<UUID, ChainRow> byIds(UUID companyId, Collection<UUID> ids);

    /** The live (non-cancelled) redelivery of each of these orders, keyed by the order it redelivers. */
    Map<UUID, ChainRow> liveRedeliveriesOf(UUID companyId, Collection<UUID> parentIds);

    /** The highest attempt number issued in a chain so far, cancelled attempts included; 0 when none. */
    int lastAttemptOf(UUID companyId, UUID rootOrderId);
}
