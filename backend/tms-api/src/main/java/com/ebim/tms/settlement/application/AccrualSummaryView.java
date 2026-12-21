package com.ebim.tms.settlement.application;

import com.ebim.tms.settlement.domain.AccrualBasis;
import com.ebim.tms.settlement.domain.AccrualStatus;
import com.ebim.tms.settlement.domain.FreightAccrual;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** An accrual in a list (V65). {@code balance} is negative when invoiced above what was accrued. */
@DeclaredNullability
public record AccrualSummaryView(
        UUID id,
        UUID tripId,
        @Nullable String shipmentNumber,
        @Nullable UUID carrierId,
        @Nullable String carrierName,
        String currency,
        AccrualStatus status,
        AccrualBasis basis,
        LocalDate serviceDate,
        BigDecimal accruedAmount,
        BigDecimal consumedAmount,
        BigDecimal reversedAmount,
        BigDecimal balance,
        OffsetDateTime createdAt) {

    public static AccrualSummaryView of(FreightAccrual accrual, String shipmentNumber, String carrierName) {
        return new AccrualSummaryView(accrual.id(), accrual.tripId(), shipmentNumber, accrual.carrierId(),
                carrierName, accrual.currency(), accrual.status(), accrual.basis(),
                accrual.serviceDate(), accrual.accruedAmount(), accrual.consumedAmount(),
                accrual.reversedAmount(), accrual.balance(), accrual.createdAt());
    }
}
