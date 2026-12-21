package com.ebim.tms.settlement.application;

import com.ebim.tms.settlement.application.port.FiscalDocumentValidationPort;
import com.ebim.tms.settlement.domain.CarrierInvoice;
import com.ebim.tms.settlement.domain.CarrierInvoiceLine;
import com.ebim.tms.settlement.domain.ChargeCode;
import com.ebim.tms.settlement.domain.ExpectedBasis;
import com.ebim.tms.settlement.domain.FreightDiscrepancy;
import com.ebim.tms.settlement.domain.FreightMatch;
import com.ebim.tms.settlement.domain.FreightMatcher;
import com.ebim.tms.settlement.domain.InvoiceStatus;
import com.ebim.tms.settlement.domain.MatchStatus;
import com.ebim.tms.settlement.domain.PayableExport;
import com.ebim.tms.settlement.domain.SettlementApproval;
import com.ebim.tms.settlement.domain.tax.DocumentKind;
import com.ebim.tms.settlement.domain.tax.TaxRegimeCode;
import com.ebim.tms.settlement.domain.tax.WithholdingBase;
import com.ebim.tms.settlement.domain.tax.WithholdingKind;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.reference.TripCostLookupPort;
import com.ebim.tms.shared.reference.TripSettlementLookupPort;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One invoice, with everything a freight auditor needs to answer <em>why</em> (migration V46).
 *
 * <p>The design rule for this record: <b>the reasoning is not hidden behind a status.</b> A screen
 * showing DISCREPANCY and nothing else forces somebody to reconstruct the comparison by hand, which
 * is the work this module exists to remove. So every line carries what TMS expected beside what was
 * billed, and every difference carries the sentence that explains it.
 */
@DeclaredNullability
public record CarrierInvoiceView(
        UUID id,
        UUID carrierId,
        @Nullable String carrierName,
        String invoiceNumber,
        LocalDate invoiceDate,
        String currency,
        BigDecimal totalAmount,
        InvoiceStatus status,
        Set<InvoiceStatus> allowedTransitions,
        @Nullable String externalReference,
        OffsetDateTime receivedAt,
        @Nullable String notes,
        long version,
        List<LineView> lines,
        @Nullable MatchView match,
        List<FreightDiscrepancyView> discrepancies,
        List<ApprovalView> approvals,
        @Nullable PayableExportView export,
        /** The V66 fiscal part: breakdown, fiscal identity, notes, withholdings (ADR-027). */
        FiscalView fiscal,
        /** V67 (ADR-023 section 2): frozen at approval; null before it and on pre-V67 approvals. */
        @Nullable LocalDate dueDate,
        BigDecimal paidAmount,
        @Nullable String onHoldReason,
        @Nullable LocalDate scheduledPaymentDate) {

    /**
     * The fiscal part of the document, under the regime it was received with (V66, ADR-024 part 2,
     * ADR-027). TMS received this document and checked its shape; it issued nothing.
     *
     * @param netAmount            an invoice's total less approved credit notes plus approved debit
     *                             notes; null on a note
     * @param electronicValidation what the tax authority says of the document - always
     *                             {@code EXTERNAL_DEPENDENCY} today, never "valid" (ADR-024 part 2,
     *                             item 4); null without a fiscal identity
     */
    @DeclaredNullability
    public record FiscalView(
            @Nullable String fiscalCountry,
            @Nullable TaxRegimeCode regime,
            @Nullable String vatLabel,
            DocumentKind documentKind,
            @Nullable String fiscalDocumentCode,
            int effectiveSign,
            @Nullable String documentNumber,
            @Nullable String issuerTaxId,
            @Nullable BigDecimal subtotalAmount,
            @Nullable BigDecimal taxRate,
            @Nullable BigDecimal taxAmount,
            @Nullable UUID referencedInvoiceId,
            @Nullable String referencedInvoiceNumber,
            @Nullable BigDecimal netAmount,
            List<NoteView> notes,
            List<WithholdingView> withholdings,
            BigDecimal withholdingTotalAmount,
            FiscalDocumentValidationPort.@Nullable FiscalDocumentValidationStatus electronicValidation) {

        public static FiscalView of(CarrierInvoice invoice, String referencedInvoiceNumber, BigDecimal netAmount,
                List<NoteView> notes, FiscalDocumentValidationPort.FiscalDocumentValidationStatus validation) {
            com.ebim.tms.settlement.domain.tax.TaxRegime regime = invoice.fiscalCountry() == null ? null
                    : com.ebim.tms.settlement.domain.tax.TaxRegimes.forCountry(invoice.fiscalCountry());
            return new FiscalView(invoice.fiscalCountry(), regime == null ? null : regime.code(),
                    regime == null ? null : regime.vatLabel(), invoice.documentKind(),
                    invoice.fiscalDocumentCode(), invoice.effectiveSign(), invoice.fiscalDocumentNumber(),
                    invoice.issuerTaxId(), invoice.subtotalAmount(), invoice.taxRate(), invoice.taxAmount(),
                    invoice.referencedInvoiceId(), referencedInvoiceNumber, netAmount, List.copyOf(notes),
                    WithholdingView.of(invoice), invoice.withholdingTotal(), validation);
        }
    }

    /**
     * One withholding of the document (ADR-027): what TMS computed, what applies, and its certificate.
     *
     * @param computedAmount what the rules called for; differs from {@code amount} only with an override
     */
    @DeclaredNullability
    public record WithholdingView(WithholdingKind kind, String label, @Nullable String code, WithholdingBase base,
            BigDecimal baseAmount, BigDecimal rate, BigDecimal computedAmount, BigDecimal amount,
            @Nullable String overrideReason, @Nullable String certificateNumber, @Nullable LocalDate certificateDate) {

        public static List<WithholdingView> of(CarrierInvoice invoice) {
            return invoice.withholdings().stream()
                    .map(withholding -> new WithholdingView(withholding.kind(), withholding.kind().label(),
                            withholding.code(), withholding.base(), withholding.baseAmount(),
                            withholding.rate(), withholding.computedAmount(), withholding.amount(),
                            withholding.overrideReason(), withholding.certificateNumber(),
                            withholding.certificateDate()))
                    .toList();
        }
    }

    /** A credit or debit note that corrects this invoice, as the invoice lists it. */
    @DeclaredNullability
    public record NoteView(UUID id, DocumentKind documentKind, @Nullable String fiscalDocumentCode,
            String invoiceNumber, LocalDate invoiceDate, BigDecimal totalAmount, InvoiceStatus status) {

        public static NoteView of(CarrierInvoice note) {
            return new NoteView(note.id(), note.documentKind(), note.fiscalDocumentCode(),
                    note.invoiceNumber(), note.invoiceDate(), note.totalAmount(), note.status());
        }
    }

    /**
     * One billed line beside what TMS knows about the shipment it names.
     *
     * @param chargeCode       which charge the line bills (V64); {@code FREIGHT} for a V46 line
     * @param expectedAmount   what <b>this line</b> is compared against (V64): the estimate's
     *                         component of its charge, or for an all-in line the shipment's figure
     *                         less its other lines' components. <b>Null when it cannot be known</b> -
     *                         never zero - and for a penalty, a duplicate or a foreign shipment,
     *                         which are compared with nothing. Shown whether or not the match opened
     *                         anything: within tolerance the comparison is information, not a block
     * @param expectedBasis    what {@code expectedAmount} is: the closed actual or the estimate
     * @param differenceAmount billed minus expected, null when there is no expected figure
     * @param shipmentNumber   null when the line names no shipment, or one this carrier did not run
     */
    @DeclaredNullability
    public record LineView(
            UUID id,
            int lineNumber,
            @Nullable UUID tripId,
            @Nullable String shipmentNumber,
            ChargeCode chargeCode,
            String description,
            @Nullable BigDecimal quantity,
            @Nullable BigDecimal unitAmount,
            BigDecimal lineAmount,
            @Nullable BigDecimal expectedAmount,
            @Nullable ExpectedBasis expectedBasis,
            @Nullable BigDecimal actualAmount,
            @Nullable BigDecimal differenceAmount,
            /** Why the shipper deducts, on a PENALTY line (V66). */
            @Nullable String penaltyReason,
            com.ebim.tms.settlement.domain.@Nullable PenaltyReferenceType penaltyReferenceType,
            @Nullable UUID penaltyReferenceId) {
    }

    /**
     * The verdict and what produced it.
     *
     * @param toleranceAbsolute   what was compared against, snapshotted - a tolerance widened next
     *                            month must not restate why this invoice matched
     */
    @DeclaredNullability
    public record MatchView(
            MatchStatus status,
            @Nullable BigDecimal expectedAmount,
            @Nullable BigDecimal actualAmount,
            BigDecimal invoicedAmount,
            @Nullable BigDecimal differenceAmount,
            /** What {@code expectedAmount} is (V64): ACTUAL, ESTIMATED, MIXED; null before V64. */
            @Nullable ExpectedBasis expectedBasis,
            @Nullable BigDecimal toleranceAbsolute,
            @Nullable BigDecimal tolerancePercentage,
            int matchedTripCount,
            int unmatchedLineCount,
            OffsetDateTime computedAt) {
    }

    @DeclaredNullability
    public record ApprovalView(
            UUID id, SettlementApproval.Decision decision, UUID decidedBy, OffsetDateTime decidedAt,
            @Nullable String comment) {
    }

    public static CarrierInvoiceView of(CarrierInvoice invoice, String carrierName, FreightMatch match,
            List<FreightDiscrepancy> discrepancies, List<SettlementApproval> approvals, PayableExport export,
            Map<UUID, TripSettlementLookupPort.TripSettlementSummary> trips,
            Map<UUID, TripCostLookupPort.TripCostSummary> costs, FiscalView fiscal) {

        // The matcher's own per-line split, so the screen shows the figures a match would raise
        // differences from - computed, never stored, and therefore always against today's costs.
        Map<UUID, FreightMatcher.LineExpectation> expectations = FreightMatcher.lineExpectations(
                SettlementService.matcherLines(invoice, trips),
                SettlementService.matcherCosts(trips, costs, invoice.carrierId()));
        List<LineView> lines = invoice.lines().stream()
                .map(line -> toLineView(line, invoice.carrierId(), trips, costs, expectations.get(line.id())))
                .toList();

        return new CarrierInvoiceView(invoice.id(), invoice.carrierId(), carrierName, invoice.invoiceNumber(),
                invoice.invoiceDate(), invoice.currency(), invoice.totalAmount(), invoice.status(),
                invoice.status().allowedTransitions(), invoice.externalReference(), invoice.receivedAt(),
                invoice.notes(), invoice.version(), lines,
                match == null ? null : new MatchView(match.status(), match.expectedAmount(),
                        match.actualAmount(), match.invoicedAmount(), match.differenceAmount(),
                        match.expectedBasis(), match.toleranceAbsolute(), match.tolerancePercentage(), match.matchedTripCount(),
                        match.unmatchedLineCount(), match.computedAt()),
                discrepancies.stream().map(FreightDiscrepancyView::of).toList(),
                approvals.stream()
                        .map(approval -> new ApprovalView(approval.id(), approval.decision(),
                                approval.decidedBy(), approval.decidedAt(), approval.comment()))
                        .toList(),
                export == null ? null : PayableExportView.of(export, true),
                fiscal, invoice.dueDate(), invoice.paidAmount(), invoice.onHoldReason(),
                invoice.scheduledPaymentDate());
    }

    private static LineView toLineView(CarrierInvoiceLine line, UUID invoiceCarrierId,
            Map<UUID, TripSettlementLookupPort.TripSettlementSummary> trips,
            Map<UUID, TripCostLookupPort.TripCostSummary> costs, FreightMatcher.LineExpectation expectation) {
        TripSettlementLookupPort.TripSettlementSummary trip =
                line.tripId() == null ? null : trips.get(line.tripId());
        // A shipment this carrier did not run is shown as unnamed, matching how the matcher treats
        // it: comparing an amount against somebody else's work would be worse than showing a gap.
        boolean theirs = trip != null && invoiceCarrierId.equals(trip.carrierId());
        TripCostLookupPort.TripCostSummary cost =
                theirs ? costs.get(line.tripId()) : null;

        BigDecimal expected = expectation == null ? null : expectation.expectedAmount();
        return new LineView(line.id(), line.lineNumber(), line.tripId(),
                theirs ? trip.shipmentNumber() : null,
                line.chargeCode(), line.description(), line.quantity(), line.unitAmount(), line.lineAmount(),
                expected,
                expected == null ? null : expectation.basis(),
                cost == null ? null : cost.actualAmount(),
                // Null, not zero: without an expected figure there is no difference to state.
                expected == null ? null : line.lineAmount().subtract(expected),
                line.penaltyReason(), line.penaltyReferenceType(), line.penaltyReferenceId());
    }
}
