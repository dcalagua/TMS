package com.ebim.tms.orders.application;

import com.ebim.tms.orders.domain.OrderStatus;
import com.ebim.tms.orders.domain.RescheduleReason;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * What an order has been through after it met the plan (V95, ADR-043), on every order row: how many times
 * it was rescheduled and the last time, and where it sits in a redelivery chain. Derived on read - the
 * labels «Reprogramado (n)», «Reeditado → PV-100-R1» and «Reedición de PV-100» - never a status.
 *
 * @param rescheduleCount   0 when never rescheduled
 * @param lastReschedule    null when never rescheduled
 * @param redeliveryOf      the order this one redelivers, null for an ordinary order
 * @param rootOrderId       the first order of the chain, null for an ordinary order
 * @param redeliveryAttempt the n of {@code <root>-R<n>}, null for an ordinary order
 * @param redeliveredBy     this order's live (non-cancelled) redelivery, null when it has none
 */
@DeclaredNullability
public record OrderAttempts(int rescheduleCount, @Nullable RescheduleSummary lastReschedule,
        @Nullable OrderLink redeliveryOf, @Nullable UUID rootOrderId, @Nullable Integer redeliveryAttempt,
        @Nullable OrderLink redeliveredBy) {

    public static final OrderAttempts NONE = new OrderAttempts(0, null, null, null, null, null);

    /** The last date change. */
    @DeclaredNullability
    public record RescheduleSummary(LocalDate fromServiceDate, LocalDate toServiceDate, RescheduleReason reasonCode,
            OffsetDateTime createdAt) {
    }

    /** Another order of the chain. */
    @DeclaredNullability
    public record OrderLink(UUID id, String orderNumber, OrderStatus status) {
    }
}
