package com.ebim.tms.settlement.application;

import com.ebim.tms.settlement.application.port.CostToServeQueriesPort.GroupBy;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.settings.CostAllocationBasis;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The cost-to-serve report (V68, ADR-026 section 7). Money is per currency, never summed across
 * currencies. <b>There is no margin</b>: TMS has no sales tariff, so it reports what serving cost and
 * nothing about what it earned ({@link #marginAvailable} is always false and says so to every client).
 *
 * @param basis the company's basis today; each run keeps the basis it was computed with
 */
@DeclaredNullability
public record CostToServeView(
        LocalDate from,
        LocalDate to,
        GroupBy groupBy,
        CostAllocationBasis basis,
        boolean marginAvailable,
        String marginNote,
        List<Totals> totals,
        List<Group> groups) {

    public static final String NO_MARGIN_NOTE =
            "No margin: TMS has no sales tariff, so it reports the cost to serve and not what was earned.";

    /**
     * @param key   the customer label, destination id or route id; null for "none"
     * @param label what a person reads; null for "none"
     * @param costPerKg     null when the rows that received cost weigh nothing known
     * @param costPerM3     null when they have no known volume
     * @param costPerOrder  null when no order received cost
     */
    @DeclaredNullability
    public record Group(
            @Nullable String key,
            @Nullable String label,
            String currency,
            long trips,
            long orders,
            long unallocatedOrders,
            BigDecimal cost,
            BigDecimal weightKg,
            BigDecimal volumeM3,
            @Nullable BigDecimal costPerKg,
            @Nullable BigDecimal costPerM3,
            @Nullable BigDecimal costPerOrder) {
    }

    /**
     * The range in one currency, by run.
     *
     * @param tripsNotAllocated runs with a cost and no measurable order: the cost stayed on the trip
     * @param unallocatedOrders orders that received nothing because their base was unknown
     */
    @DeclaredNullability
    public record Totals(
            String currency,
            long trips,
            BigDecimal cost,
            BigDecimal allocated,
            long tripsNotAllocated,
            long unallocatedOrders,
            long invoicedTrips,
            long actualTrips,
            long estimatedTrips,
            @Nullable BigDecimal costPerKg) {
    }
}
