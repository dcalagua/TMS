package com.ebim.tms.settlement.application;

import com.ebim.tms.settlement.domain.CarrierPayment;
import com.ebim.tms.settlement.domain.CarrierPaymentRequest;
import com.ebim.tms.settlement.domain.InvoiceStatus;
import com.ebim.tms.settlement.domain.PaymentRequestStatus;
import com.ebim.tms.settlement.domain.PaymentSource;
import com.ebim.tms.settlement.domain.tax.DocumentKind;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One invoice as a payable (V67, ADR-023 section 2): what is owed, when, what was paid and what is
 * waiting for a second person. TMS records payments; it makes none (D-01).
 *
 * @param payableAmount  net, less the withholdings: what the carrier itself is paid
 * @param openBalance    payable less paid
 * @param daysOverdue    days past the due date while something is still owed; null otherwise
 * @param allowedActions what a person may do now, so the screen renders what the server allows
 */
@DeclaredNullability
public record PayableView(
        UUID invoiceId,
        String invoiceNumber,
        DocumentKind documentKind,
        @Nullable String fiscalDocumentCode,
        UUID carrierId,
        @Nullable String carrierName,
        String currency,
        InvoiceStatus status,
        LocalDate invoiceDate,
        @Nullable LocalDate dueDate,
        @Nullable Integer paymentTermsDays,
        @Nullable LocalDate scheduledPaymentDate,
        @Nullable String onHoldReason,
        BigDecimal netAmount,
        /** One per kind (ADR-027): Peru's detraction or retention, Ecuador's income-tax and VAT withholdings. */
        List<CarrierInvoiceView.WithholdingView> withholdings,
        BigDecimal withholdingTotalAmount,
        BigDecimal payableAmount,
        BigDecimal paidAmount,
        BigDecimal openBalance,
        @Nullable Integer daysOverdue,
        Set<Action> allowedActions,
        List<PaymentView> payments,
        List<PaymentRequestView> requests) {

    /** The office's moves on a payable. Recording a payment is always the two-step request/confirm. */
    public enum Action { SCHEDULE, HOLD, RELEASE, REQUEST_PAYMENT }

    @DeclaredNullability
    public record PaymentView(UUID id, String paymentReference, LocalDate paidOn, BigDecimal amount, String currency,
            List<com.ebim.tms.settlement.domain.ReportedWithholding> withholdings, PaymentSource source,
            @Nullable UUID recordedBy, @Nullable UUID confirmedBy, OffsetDateTime createdAt) {

        static PaymentView of(CarrierPayment payment) {
            return new PaymentView(payment.id(), payment.paymentReference(), payment.paidOn(), payment.amount(),
                    payment.currency(), payment.reportedWithholdings(), payment.source(), payment.recordedBy(),
                    payment.confirmedBy(), payment.createdAt());
        }
    }

    @DeclaredNullability
    public record PaymentRequestView(UUID id, String paymentReference, LocalDate paidOn, BigDecimal amount,
            String currency, List<com.ebim.tms.settlement.domain.ReportedWithholding> withholdings,
            PaymentRequestStatus status, UUID requestedBy,
            OffsetDateTime requestedAt, @Nullable UUID decidedBy, @Nullable OffsetDateTime decidedAt,
            @Nullable String decisionComment) {

        static PaymentRequestView of(CarrierPaymentRequest request) {
            var detail = request.detail();
            return new PaymentRequestView(request.id(), detail.paymentReference(), detail.paidOn(), detail.amount(),
                    detail.currency(), detail.withholdings(), request.status(), request.requestedBy(),
                    request.requestedAt(), request.decidedBy(), request.decidedAt(), request.decisionComment());
        }
    }
}
