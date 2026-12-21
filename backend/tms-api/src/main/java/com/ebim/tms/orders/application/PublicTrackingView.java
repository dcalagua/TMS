package com.ebim.tms.orders.application;

import com.ebim.tms.orders.domain.CustomerTrackingStatus;
import com.ebim.tms.orders.domain.TrackingTimeline.StepCode;
import com.ebim.tms.orders.domain.TrackingTimeline.StepState;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.time.OffsetDateTime;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Everything a customer tracking link publishes (ADR-029 decision 4, T5) - and, by omission, the list of
 * what it does not: no prices or amounts, no weights or volumes, no other order, no address beyond the
 * destination's name, no driver, no phone, no photo or signature, and no internal id of any kind.
 *
 * <p>The shape is fixed by a test that compares the JSON keys, so adding a field here is a deliberate
 * disclosure decision and fails that test until it is made on purpose.
 *
 * @param reference the sending system's reference for the order (else the customer's own), or null
 * @param vehiclePlate masked or null, per {@code company_settings.tracking_plate_display}
 * @param timeZone the company's zone, so the page shows times as the operation counts them
 * @param expiresAt when this link stops working
 * @param survey whether the page may ask for a rating, and whether one was given (V80, ADR-029
 *     addendum) - the rating only, never the comment
 */
@DeclaredNullability
public record PublicTrackingView(
        String companyName,
        String orderNumber,
        @Nullable String reference,
        @Nullable String destinationName,
        CustomerTrackingStatus status,
        List<Step> timeline,
        @Nullable ArrivalWindow arrivalWindow,
        @Nullable String carrierName,
        @Nullable String vehiclePlate,
        @Nullable ProofOfDelivery proofOfDelivery,
        String timeZone,
        OffsetDateTime expiresAt,
        OffsetDateTime generatedAt,
        Survey survey) {

    public PublicTrackingView {
        timeline = List.copyOf(timeline);
    }

    /** The same view with the survey block replaced. */
    public PublicTrackingView withSurvey(Survey replacement) {
        return new PublicTrackingView(companyName, orderNumber, reference, destinationName, status, timeline,
                arrivalWindow, carrierName, vehiclePlate, proofOfDelivery, timeZone, expiresAt, generatedAt,
                replacement);
    }

    /**
     * @param available the order reached a delivery outcome (delivered, partly, rejected, not delivered)
     *     and no rating is on file yet - the page shows the form
     * @param submitted a rating is on file for this order
     * @param rating the stars on file, or null
     */
    @DeclaredNullability
    public record Survey(boolean available, boolean submitted, @Nullable Integer rating) {
        public static final Survey NONE = new Survey(false, false, null);
    }

    /**
     * @param at null when nothing dated it
     * @param outcome on the OUTCOME step once reached: DELIVERED, PARTIALLY_DELIVERED, REJECTED,
     *     NOT_DELIVERED or CANCELLED
     */
    @DeclaredNullability
    public record Step(StepCode code, StepState state, @Nullable OffsetDateTime at,
            @Nullable CustomerTrackingStatus outcome) {
    }

    /** What an arrival window is drawn around. */
    public enum ArrivalBasis {
        /** ADR-011's estimate. */
        ESTIMATE,
        /** The stop's own window. */
        SERVICE_WINDOW
    }

    @DeclaredNullability
    public record ArrivalWindow(OffsetDateTime from, OffsetDateTime to, ArrivalBasis basis) {
    }

    /** @param receiverName first name and initial only */
    @DeclaredNullability
    public record ProofOfDelivery(@Nullable String receiverName, OffsetDateTime deliveredAt) {
    }
}
