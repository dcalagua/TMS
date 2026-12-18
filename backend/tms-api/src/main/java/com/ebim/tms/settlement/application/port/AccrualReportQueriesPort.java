package com.ebim.tms.settlement.application.port;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** The accrual aging report's reads. Implemented in {@code infrastructure} over JDBC. */
public interface AccrualReportQueriesPort {

    record AgingRow(UUID carrierId, String currency, long accruals, BigDecimal days0To30,
            BigDecimal days31To60, BigDecimal days61To90, BigDecimal over90, BigDecimal total) {
    }

    List<AgingRow> aging(UUID companyId, LocalDate asOf, OffsetDateTime cutoff);
}
