package com.ebim.tms.settlement.application;

import com.ebim.tms.settlement.domain.AccrualEntryType;
import com.ebim.tms.settlement.domain.AccrualSourceType;
import com.ebim.tms.settlement.domain.FreightAccrualEntry;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One movement of an accrual (V65). {@code amount} is signed: what it did to the balance. */
@DeclaredNullability
public record AccrualEntryView(
        UUID id,
        AccrualEntryType entryType,
        BigDecimal amount,
        LocalDate period,
        AccrualSourceType sourceType,
        String sourceKey,
        @Nullable UUID carrierInvoiceId,
        @Nullable String reason,
        @Nullable UUID createdBy,
        OffsetDateTime createdAt) {

    public static AccrualEntryView of(FreightAccrualEntry entry) {
        return new AccrualEntryView(entry.id(), entry.entryType(), entry.amount(), entry.period(),
                entry.sourceType(), entry.sourceKey(), entry.carrierInvoiceId(), entry.reason(),
                entry.createdBy(), entry.createdAt());
    }
}
