package com.ebim.tms.settlement.application;

import com.ebim.tms.settlement.domain.AccrualEntryType;
import com.ebim.tms.settlement.domain.AccrualSourceType;
import com.ebim.tms.settlement.domain.GlConcept;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The accrual journal of one accounting period, for the ERP to book (V65, ADR-023). One row per
 * movement, a debit and a credit each, amounts positive. There is no general ledger here: this is a
 * file. {@code warnings} names every concept that had no GL mapping - its account is left empty,
 * never invented.
 */
@DeclaredNullability
public record AccrualJournalView(String period, List<Row> rows, List<String> warnings) {

    public AccrualJournalView {
        rows = List.copyOf(rows);
        warnings = List.copyOf(warnings);
    }

    @DeclaredNullability
    public record Row(
            UUID entryId,
            LocalDate entryDate,
            AccrualEntryType entryType,
            AccrualSourceType sourceType,
            String sourceKey,
            UUID tripId,
            @Nullable String shipmentNumber,
            @Nullable String carrierCode,
            @Nullable String carrierName,
            @Nullable String invoiceNumber,
            String currency,
            BigDecimal amount,
            GlConcept debitConcept,
            @Nullable String debitAccount,
            @Nullable String debitCostCenter,
            GlConcept creditConcept,
            @Nullable String creditAccount,
            @Nullable String creditCostCenter,
            @Nullable String reason) {
    }
}
