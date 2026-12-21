package com.ebim.tms.planning.application;

import com.ebim.tms.planning.domain.DeliveryResult;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.reference.CashPaymentMethod;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * «Mi caja» (V98, ADR-046, plan item 2.3): what a driver - or a carrier operator, for the whole carrier -
 * collected on the trips of one operating day, per currency and method, per trip and stop; what is still to
 * collect; and where the cash hand-over stands. Amounts are never converted. TMS records; it moves no money.
 *
 * @param scope whose trips these are
 */
@DeclaredNullability
public record PortalCashSummaryView(LocalDate date, Scope scope, List<CurrencyTotal> totals, List<TripCash> trips) {

    /** Whose trips the summary covers. */
    public enum Scope {
        /** The caller's own trips. */
        DRIVER,
        /** Every trip of the caller's carrier. */
        CARRIER
    }

    /** Where the cash of a trip and currency stands with the office. */
    public enum HandoverState {
        /** There is cash in no count. */
        NOT_COUNTED,
        /** Counted, waiting for the second pair of eyes. */
        PENDING,
        /** Every coin counted and confirmed. */
        CONFIRMED
    }

    /** What an item is collected for. */
    public enum ItemKind {
        /** An order with cash-on-delivery terms. */
        ORDER,
        /** A collection task (V98). */
        TASK
    }

    /** Net per method. */
    @DeclaredNullability
    public record ByMethod(BigDecimal cash, BigDecimal transfer, BigDecimal yapePlin, BigDecimal check,
            BigDecimal credit) {
    }

    /**
     * One currency over the day.
     *
     * @param paid money collected (every method but CREDIT)
     * @param toHandIn cash and cheques: what the driver holds
     * @param handedIn what the office counted in confirmed hand-overs
     * @param pendingHandIn cash and cheques not in a confirmed count yet
     * @param stillToCollect what the orders and tasks of these trips still ask
     */
    @DeclaredNullability
    public record CurrencyTotal(String currency, ByMethod byMethod, BigDecimal paid, BigDecimal credit,
            BigDecimal toHandIn, BigDecimal handedIn, BigDecimal pendingHandIn, BigDecimal stillToCollect) {
    }

    @DeclaredNullability
    public record TripCash(UUID tripId, String shipmentNumber, TripStatus tripStatus, @Nullable String driverName,
            List<TripCurrency> currencies, List<StopCash> stops) {
    }

    @DeclaredNullability
    public record TripCurrency(String currency, ByMethod byMethod, BigDecimal paid, BigDecimal credit,
            BigDecimal toHandIn, BigDecimal stillToCollect, Handover handover) {
    }

    /**
     * Where the trip's hand-over stands in a currency.
     *
     * @param outstanding cash and cheques not in a confirmed count
     */
    @DeclaredNullability
    public record Handover(HandoverState status, BigDecimal expectedAmount, BigDecimal handedAmount,
            BigDecimal outstanding) {
    }

    @DeclaredNullability
    public record StopCash(UUID stopId, int sequence, @Nullable String destinationName, List<Item> items) {
    }

    /**
     * An order with terms, or a collection task, at the stop.
     *
     * @param label the order number, or the task's document number
     * @param collectedHere net collected on this trip
     * @param remaining what is still to collect (zero when nothing more may be collected)
     * @param deliveryResult the order's result on this trip; null for a task
     */
    @DeclaredNullability
    public record Item(ItemKind kind, UUID id, String label, @Nullable String customerName, String currency,
            BigDecimal amount, BigDecimal collectedHere, BigDecimal remaining, @Nullable DeliveryResult deliveryResult,
            List<Payment> collections) {
    }

    @DeclaredNullability
    public record Payment(CashPaymentMethod method, BigDecimal amount, @Nullable String reference,
            OffsetDateTime collectedAt) {
    }
}
