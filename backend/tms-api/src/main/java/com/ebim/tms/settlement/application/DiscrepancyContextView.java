package com.ebim.tms.settlement.application;

import com.ebim.tms.settlement.domain.DiscrepancyType;
import com.ebim.tms.settlement.domain.FreightDiscrepancy;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

/**
 * One freight discrepancy with everything the reconciliation knew when it raised it: the invoice
 * line, what TMS expected and on what basis, the tolerance applied, the rate card's components for
 * the trip and the invoice's tax reading. Read-only, for explaining a difference (ADR-030, IA-3) -
 * nothing here can change it.
 *
 * @param line the invoiced line the discrepancy is on, or {@code null} for an invoice-level one
 * @param match the reconciliation summary (tolerances included), or {@code null} before matching
 * @param rateComponents the trip's estimated cost by rate component ({@code RateComponent} names),
 *     empty when the trip was never rated
 * @param otherOpenDiscrepancies open discrepancies on the same invoice besides this one
 */
public record DiscrepancyContextView(
        UUID discrepancyId,
        DiscrepancyType type,
        FreightDiscrepancy.Status status,
        BigDecimal expectedAmount,
        BigDecimal invoicedAmount,
        BigDecimal differenceAmount,
        String detail,
        InvoiceFacts invoice,
        CarrierInvoiceView.LineView line,
        CarrierInvoiceView.MatchView match,
        Map<String, BigDecimal> rateComponents,
        String rateCurrency,
        int otherOpenDiscrepancies) {

    public DiscrepancyContextView {
        rateComponents = rateComponents == null ? Map.of() : Map.copyOf(rateComponents);
    }

    /**
     * The invoice header, minimised: no carrier tax id, no notes, no payment detail.
     *
     * @param regime the tax regime applied to the received document (ADR-027), or {@code null}
     */
    public record InvoiceFacts(
            UUID invoiceId,
            String invoiceNumber,
            String currency,
            BigDecimal totalAmount,
            String status,
            int lineCount,
            String fiscalCountry,
            String regime,
            String vatLabel,
            BigDecimal subtotalAmount,
            BigDecimal taxRate,
            BigDecimal taxAmount,
            BigDecimal withholdingTotalAmount) {
    }
}
