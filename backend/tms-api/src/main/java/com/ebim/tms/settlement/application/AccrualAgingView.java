package com.ebim.tms.settlement.application;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The open accrual balance at a date, by carrier and currency, in age buckets counted from the
 * service date (V65, ADR-023). Currencies are never added together.
 */
@DeclaredNullability
public record AccrualAgingView(LocalDate asOf, List<Row> rows) {

    public AccrualAgingView {
        rows = List.copyOf(rows);
    }

    @DeclaredNullability
    public record Row(
            @Nullable UUID carrierId,
            @Nullable String carrierName,
            String currency,
            long accruals,
            BigDecimal days0To30,
            BigDecimal days31To60,
            BigDecimal days61To90,
            BigDecimal over90,
            BigDecimal total) {
    }
}
