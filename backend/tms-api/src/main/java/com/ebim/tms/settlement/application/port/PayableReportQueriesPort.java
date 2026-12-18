package com.ebim.tms.settlement.application.port;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The payables reports' reads: aging, due list and summary (V67). Implemented in {@code infrastructure} over JDBC. */
public interface PayableReportQueriesPort {

    record AgingRow(UUID carrierId, String currency, String bucket, BigDecimal amount, long invoices) {
    }

    record DueRow(UUID invoiceId, String invoiceNumber, UUID carrierId, String currency, String status,
            LocalDate invoiceDate, LocalDate dueDate, BigDecimal paidAmount, BigDecimal payableAmount,
            BigDecimal openBalance) {
    }

    record SummaryRow(String currency, long overdueCount, BigDecimal overdueAmount, long dueSoonCount,
            BigDecimal dueSoonAmount) {
    }

    List<AgingRow> aging(UUID companyId, LocalDate asOf);

    List<DueRow> due(UUID companyId, LocalDate until, UUID carrierId, int limit);

    List<SummaryRow> summary(UUID companyId, LocalDate today, LocalDate until);
}
