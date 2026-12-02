package com.ebim.tms.orders.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ebim.tms.orders.domain.OrderPriority;
import com.ebim.tms.orders.domain.OrderStatus;
import com.ebim.tms.orders.domain.RescheduleReason;
import com.ebim.tms.orders.domain.TransportOrder;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.reference.OrderAmounts;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The pure rules of «Reprogramar» and «Reeditar» (V95, ADR-043), without a database. */
class RescheduleRulesTest {

    private static final LocalDate DAY = LocalDate.of(2027, 1, 10);

    @Test
    @DisplayName("a reason is a known code; OTHER needs a note; the note is trimmed and bounded")
    void reasons() {
        assertThat(RescheduleRequests.reason("customer_absent", "  ").code()).isEqualTo(RescheduleReason.CUSTOMER_ABSENT);
        assertThat(RescheduleRequests.reason("CUSTOMER_ABSENT", "  ").note()).isNull();
        assertThat(RescheduleRequests.reason("OTHER", " feriado ").note()).isEqualTo("feriado");
        assertThatThrownBy(() -> RescheduleRequests.reason("OTHER", null)).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> RescheduleRequests.reason("TOMORROW", null)).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> RescheduleRequests.reason("NO_STOCK", "x".repeat(501)))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    @DisplayName("the new date is today or later")
    void dates() {
        RescheduleRequests.requireNotPast(DAY, DAY);
        assertThatThrownBy(() -> RescheduleRequests.requireNotPast(DAY.minusDays(1), DAY))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    @DisplayName("rescheduling is not an edit: READY_FOR_PLANNING stays, NOT_READY stays, PLANNED off its trip returns")
    void rescheduleKeepsTheRelease() {
        TransportOrder released = order();
        released.markReadyForPlanning(null);
        released.reschedule(DAY.plusDays(2), null);
        assertThat(released.status()).isEqualTo(OrderStatus.READY_FOR_PLANNING);
        assertThat(released.serviceDate()).isEqualTo(DAY.plusDays(2));

        TransportOrder draft = order();
        draft.reschedule(DAY.plusDays(1), null);
        assertThat(draft.status()).isEqualTo(OrderStatus.NOT_READY);

        TransportOrder planned = order();
        planned.markPlanned(null);
        planned.reschedule(DAY.plusDays(1), null);
        assertThat(planned.status()).isEqualTo(OrderStatus.READY_FOR_PLANNING);
    }

    @Test
    @DisplayName("an order with something still on a trip, or past planning, is not rescheduled by the entity")
    void rescheduleGuards() {
        TransportOrder onTrip = order();
        onTrip.applyLines(java.util.List.of(), new com.ebim.tms.orders.domain.DeclaredTotals(
                new BigDecimal("100"), null, null), null, null);
        onTrip.markReadyForPlanning(null);
        onTrip.allocate(new OrderAmounts(new BigDecimal("50"), BigDecimal.ZERO, BigDecimal.ZERO), null);
        assertThatThrownBy(() -> onTrip.reschedule(DAY.plusDays(1), null)).isInstanceOf(IllegalStateException.class);

        TransportOrder cancelled = order();
        cancelled.cancel("no", null);
        assertThatThrownBy(() -> cancelled.reschedule(DAY.plusDays(1), null)).isInstanceOf(IllegalStateException.class);
    }

    private static TransportOrder order() {
        return new TransportOrder(UUID.randomUUID(), "TO-1", null, null, UUID.randomUUID(), UUID.randomUUID(), null,
                null, DAY, OrderPriority.NORMAL, null, null, null);
    }
}
