package com.ebim.tms.settlement.application;

import com.ebim.tms.settlement.domain.ClaimAction;
import com.ebim.tms.settlement.domain.ClaimResolution;
import com.ebim.tms.settlement.domain.ClaimStatus;
import com.ebim.tms.settlement.domain.ClaimType;
import com.ebim.tms.settlement.domain.InvoiceStatus;
import com.ebim.tms.settlement.domain.RecoveryMethod;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** What the freight claim endpoints answer (V71). Amounts are per currency: TMS converts nothing. */
public final class FreightClaimViews {

    private FreightClaimViews() {
    }

    /** One row of the claims list. {@code ageDays} counts to today while active, to the close once filed. */
    @DeclaredNullability
    public record ClaimSummary(
            UUID id,
            String claimNumber,
            ClaimType claimType,
            ClaimStatus status,
            @Nullable ClaimResolution resolution,
            UUID carrierId,
            @Nullable String carrierName,
            UUID tripId,
            @Nullable String shipmentNumber,
            @Nullable UUID orderId,
            @Nullable String orderNumber,
            LocalDate incidentDate,
            OffsetDateTime openedAt,
            long ageDays,
            BigDecimal claimedAmount,
            @Nullable BigDecimal acceptedAmount,
            String currency,
            @Nullable RecoveryMethod recoveryMethod) {
    }

    /**
     * One claim, whole.
     *
     * @param openedByMe       whether the caller opened it - the four-eyes rule says they cannot accept
     *                         it, so a screen can say so before the button is pressed
     * @param penalties        the live penalty lines that recover it, on documents not rejected
     * @param allowedActions   what the state allows; the permission and the four eyes are re-checked
     */
    @DeclaredNullability
    public record ClaimDetail(
            ClaimSummary summary,
            String description,
            @Nullable UUID orderDeliveryId,
            @Nullable UUID tripExceptionId,
            UUID openedBy,
            boolean openedByMe,
            @Nullable UUID submittedBy,
            @Nullable OffsetDateTime submittedAt,
            @Nullable String decisionReason,
            @Nullable UUID decidedBy,
            @Nullable OffsetDateTime decidedAt,
            @Nullable UUID closedBy,
            @Nullable OffsetDateTime closedAt,
            @Nullable String closeNotes,
            @Nullable UUID settlementInvoiceId,
            @Nullable String settlementInvoiceNumber,
            @Nullable String cancellationReason,
            List<ClaimLineView> lines,
            List<ClaimEvidenceView> evidence,
            List<PenaltyLineView> penalties,
            List<ClaimAction> allowedActions,
            long version) {
    }

    /** One part of a claim, with the order line's number and material when it names one. */
    @DeclaredNullability
    public record ClaimLineView(
            UUID id,
            int lineNumber,
            @Nullable UUID orderLineId,
            @Nullable Integer orderLineNumber,
            @Nullable String materialCode,
            String description,
            @Nullable BigDecimal quantity,
            @Nullable String uom,
            BigDecimal amount) {
    }

    @DeclaredNullability
    public record ClaimEvidenceView(
            UUID id,
            String contentType,
            long sizeBytes,
            @Nullable String originalFilename,
            @Nullable String description,
            UUID uploadedBy,
            OffsetDateTime createdAt) {
    }

    /** A penalty line on a carrier document that recovers this claim. {@code amount} is negative. */
    @DeclaredNullability
    public record PenaltyLineView(UUID invoiceId, String invoiceNumber, InvoiceStatus invoiceStatus, UUID lineId,
            BigDecimal amount) {
    }

    /**
     * What a new claim would say, read from what was recorded about the trip - nothing is written.
     *
     * @param claimable       false when nobody can be claimed from: an own-fleet trip, or one that never ran
     * @param notClaimableReason why, in a sentence
     * @param suggestedType   from the delivery result or the exception type; the person can change it
     * @param refusedLines    the order lines with refused quantities, to prefill the claim's lines
     * @param existingClaims  claims already open on the same trip, so the same broken chairs are not
     *                        claimed twice
     */
    @DeclaredNullability
    public record ClaimDraft(
            UUID tripId,
            String shipmentNumber,
            @Nullable UUID carrierId,
            @Nullable String carrierName,
            boolean claimable,
            @Nullable String notClaimableReason,
            @Nullable UUID orderId,
            @Nullable String orderNumber,
            @Nullable UUID orderDeliveryId,
            @Nullable String deliveryResult,
            @Nullable String deliveryNotes,
            @Nullable BigDecimal refusedWeightKg,
            @Nullable BigDecimal refusedPallets,
            @Nullable UUID tripExceptionId,
            @Nullable String exceptionType,
            @Nullable String exceptionNotes,
            @Nullable ClaimType suggestedType,
            LocalDate incidentDate,
            List<DraftLine> refusedLines,
            List<ExistingClaim> existingClaims) {
    }

    @DeclaredNullability
    public record DraftLine(UUID orderLineId, @Nullable Integer orderLineNumber, @Nullable String materialCode,
            BigDecimal quantity, String uom, @Nullable String notes) {
    }

    @DeclaredNullability
    public record ExistingClaim(UUID id, String claimNumber, ClaimStatus status, ClaimType claimType) {
    }

    /**
     * The figures at the top of the claims screen: what is still active, by status and currency, and
     * how old it is.
     *
     * @param awaitingRecovery accepted claims whose recovery is not yet documented
     */
    @DeclaredNullability
    public record ClaimsOverview(
            long activeCount,
            long openCount,
            long underReviewCount,
            long awaitingRecovery,
            List<CurrencyTotal> currencies,
            AgeingBuckets ageing) {
    }

    /** {@code acceptedPending}: accepted and not yet recovered. */
    @DeclaredNullability
    public record CurrencyTotal(String currency, long count, BigDecimal claimedAmount, BigDecimal acceptedPending) {
    }

    /** Active claims and open exceptions by age in days: 0-7, 8-30, 31-60, more than 60. */
    @DeclaredNullability
    public record AgeingBuckets(long upTo7, long from8To30, long from31To60, long over60) {

        public static AgeingBuckets of(List<Long> ages) {
            long a = 0;
            long b = 0;
            long c = 0;
            long d = 0;
            for (long age : ages) {
                if (age <= 7) {
                    a++;
                } else if (age <= 30) {
                    b++;
                } else if (age <= 60) {
                    c++;
                } else {
                    d++;
                }
            }
            return new AgeingBuckets(a, b, c, d);
        }
    }

    /**
     * An accepted claim the invoice being keyed could deduct, as the PENALTY line it would become.
     * A proposal: the line is applied only when the person keying the invoice adds it and saves.
     *
     * @param penaltyAmount negative - a penalty is a deduction (V66)
     */
    @DeclaredNullability
    public record PenaltySuggestion(
            UUID claimId,
            String claimNumber,
            ClaimType claimType,
            UUID tripId,
            @Nullable String shipmentNumber,
            BigDecimal acceptedAmount,
            String currency,
            BigDecimal penaltyAmount,
            String penaltyReason) {
    }
}
