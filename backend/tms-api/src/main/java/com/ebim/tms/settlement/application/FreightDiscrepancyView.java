package com.ebim.tms.settlement.application;

import com.ebim.tms.settlement.domain.DiscrepancyType;
import com.ebim.tms.settlement.domain.FreightDiscrepancy;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One thing wrong with an invoice, with the figures that make it wrong (migration V46).
 *
 * <p>{@code detail} is composed server-side from those figures, so the sentence a freight auditor
 * reads and the numbers behind it cannot drift.
 */
@DeclaredNullability
public record FreightDiscrepancyView(
        UUID id,
        /** The invoice line it is about (V64), or null for the header or a shipment billed over several lines. */
        @Nullable UUID invoiceLineId,
        DiscrepancyType type,
        @Nullable BigDecimal expectedAmount,
        @Nullable BigDecimal invoicedAmount,
        @Nullable BigDecimal differenceAmount,
        String detail,
        FreightDiscrepancy.Status status,
        @Nullable String resolutionNotes,
        @Nullable OffsetDateTime resolvedAt) {

    public static FreightDiscrepancyView of(FreightDiscrepancy discrepancy) {
        return new FreightDiscrepancyView(discrepancy.id(), discrepancy.invoiceLineId(), discrepancy.type(),
                discrepancy.expectedAmount(), discrepancy.invoicedAmount(), discrepancy.differenceAmount(),
                discrepancy.detail(), discrepancy.status(), discrepancy.resolutionNotes(),
                discrepancy.resolvedAt());
    }
}
