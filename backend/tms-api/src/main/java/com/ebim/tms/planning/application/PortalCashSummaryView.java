package com.ebim.tms.planning.application;

import com.ebim.tms.shared.reference.CashPaymentMethod;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * «Mi caja» (V98, ADR-046, plan item 2.3): what a driver - or a carrier operator, for the whole carrier -
 * collected on the trips of one operating day, per currency and method, per trip and stop; what is still to
 * collect; and where the cash hand-over stands. Amounts are never converted. TMS records; it moves no money.
 *
 * @param scope DRIVER (the caller's own trips) or CARRIER (every trip of the caller's carrier)
 */
public record PortalCashSummaryView(LocalDate date, String scope, List<CurrencyTotal> totals, List<TripCash> trips) {

    /** Net per method. */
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
    public record CurrencyTotal(String currency, ByMethod byMethod, BigDecimal paid, BigDecimal credit,
            BigDecimal toHandIn, BigDecimal handedIn, BigDecimal pendingHandIn, BigDecimal stillToCollect) {
    }

    public record TripCash(UUID tripId, String shipmentNumber, String tripStatus, String driverName,
            List<TripCurrency> currencies, List<StopCash> stops) {
    }

    public record TripCurrency(String currency, ByMethod byMethod, BigDecimal paid, BigDecimal credit,
            BigDecimal toHandIn, BigDecimal stillToCollect, Handover handover) {
    }

    /**
     * Where the trip's hand-over stands in a currency.
     *
     * @param status NOT_COUNTED (cash not in any count), PENDING (counted, waiting for the second pair of eyes)
     *     or CONFIRMED (every coin counted and confirmed)
     * @param outstanding cash and cheques not in a confirmed count
     */
    public record Handover(String status, BigDecimal expectedAmount, BigDecimal handedAmount, BigDecimal outstanding) {
    }

    public record StopCash(UUID stopId, Integer sequence, String destinationName, List<Item> items) {
    }

    /**
     * An order with terms, or a collection task, at the stop.
     *
     * @param kind ORDER or TASK
     * @param label the order number, or the task's document number
     * @param collectedHere net collected on this trip
     * @param remaining what is still to collect (zero when nothing more may be collected)
     * @param deliveryResult the order's result on this trip; null for a task
     */
    public record Item(String kind, UUID id, String label, String customerName, String currency, BigDecimal amount,
            BigDecimal collectedHere, BigDecimal remaining, String deliveryResult, List<Payment> collections) {
    }

    public record Payment(CashPaymentMethod method, BigDecimal amount, String reference, OffsetDateTime collectedAt) {
    }
}
