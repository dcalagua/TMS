package com.ebim.tms.settlement.application.port;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The cost-to-serve report's reads (ADR-026). Implemented in {@code infrastructure} over JDBC. */
public interface CostToServeQueriesPort {

    /** What the report groups by; the store maps each to fixed SQL expressions, never caller text. */
    enum GroupBy {
        CUSTOMER,
        DESTINATION,
        ROUTE
    }

    /**
     * One group in one currency. Weight and volume are those of the rows that received cost, so a
     * cost per kg divides money by the kilograms that money was spread over.
     */
    record GroupRow(String key, String label, String currency, long trips, long orders,
            long unallocatedOrders, BigDecimal cost, BigDecimal weightKg, BigDecimal volumeM3) {
    }

    /** The range in one currency, over runs - so trips with no order, or none measurable, are here too. */
    record TotalsRow(String currency, long trips, BigDecimal cost, BigDecimal allocated,
            long tripsNotAllocated, long unallocatedOrders, long invoiced, long actual, long estimated,
            BigDecimal weightKg) {
    }

    List<GroupRow> groups(UUID companyId, LocalDate from, LocalDate to, GroupBy groupBy);

    List<TotalsRow> totals(UUID companyId, LocalDate from, LocalDate to);
}
