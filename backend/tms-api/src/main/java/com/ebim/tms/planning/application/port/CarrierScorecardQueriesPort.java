package com.ebim.tms.planning.application.port;

import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The carrier scorecard's reads. Implemented in {@code infrastructure} over JDBC. */
public interface CarrierScorecardQueriesPort {

    /** The key of trips run by our own vehicles: a vehicle with no carrier. */
    String OWN_FLEET = "OWN_FLEET";

    /**
     * @param carrierKey          a carrier id as text, {@value #OWN_FLEET}, or null for unattributed
     * @param trips               not cancelled - the denominator of everything about how they ran
     * @param departuresMeasured  trips carrying both a planned and an actual departure
     * @param departuresLate      of those, actual strictly after planned (no grace, as the KPI report)
     */
    record TripTotals(String carrierKey, long trips, long cancelled, long executed, long completed,
            long departuresMeasured, long departuresLate) {
    }

    /**
     * Whether stops were served inside their promised window, judged exactly as
     * {@code TripStopRepository.serviceTotalsForRange} judges it: the window end resolved on the
     * trip's date in the company's zone, compared against the recorded arrival. Measured only where a
     * stop carries both.
     */
    record StopTotals(String carrierKey, long stops, long windowsMeasured, long windowsMissed) {
    }

    /**
     * Delivery outcomes recorded on the carrier's trips. {@code shortfall} is PARTIAL, REJECTED and
     * FAILED - the customer got less than they were owed - and {@code notAttempted} stays apart, as
     * {@code DeliveryResult} keeps it.
     */
    record DeliveryTotals(String carrierKey, long recorded, long delivered, long shortfall,
            long notAttempted) {
    }

    /** Every exception raised on the carrier's trips that ran, open or resolved. */
    record ExceptionTotals(String carrierKey, long exceptions, long open) {
    }

    /**
     * The trip documents the carrier carried (ADR-018): how many were reported delivered, and of
     * those how many came back to the office signed ({@code returned_at}, the "cargo").
     */
    record DocumentTotals(String carrierKey, long documents, long delivered, long returned) {
    }

    /**
     * Offers made to each carrier on the range's shipments, by the carrier offered.
     *
     * <p>A stored {@code SENT} whose deadline is already behind {@code now} is counted as expired,
     * the reading {@code TripTender.effectiveStatus} gives: a lapse is a moment, not a write somebody
     * still owes. Drafts and offers we withdrew ourselves are not the carrier's record and are left
     * out of {@code offered}.
     *
     * @param averageResponseMinutes sent to answered, over the accepted and rejected ones carrying
     *                               both instants; null when none did
     */
    record TenderTotals(String carrierKey, long offered, long accepted, long rejected, long expired,
            long awaiting, long timed, BigDecimal averageResponseMinutes) {
    }

    /** The kilograms assigned to one attributed trip that ran, to divide its cost by. */
    record TripWeight(UUID tripId, String carrierKey, BigDecimal weightKg) {
    }

    /**
     * One trip of one carrier, with the figures the scorecard counted for it, so a percentage can be
     * checked against the rows it came from.
     *
     * @param departureLate null when the departure was not measured
     */
    @DeclaredNullability
    record TripRow(UUID tripId, String shipmentNumber, LocalDate planningDate, TripStatus status,
            @Nullable OffsetDateTime plannedDepartureAt, @Nullable OffsetDateTime actualDepartureAt,
            @Nullable Boolean departureLate, long stops, long windowsMeasured, long windowsMissed,
            long deliveriesRecorded, long deliveriesDelivered, long deliveriesShort, long exceptions) {
    }

    /** How many trips the drill-down has in all, cancelled included, before the page cap. */
    long countTrips(UUID companyId, LocalDate from, LocalDate to, String carrierKey);

    List<DeliveryTotals> deliveryTotals(UUID companyId, LocalDate from, LocalDate to);

    List<DocumentTotals> documentTotals(UUID companyId, LocalDate from, LocalDate to);

    List<ExceptionTotals> exceptionTotals(UUID companyId, LocalDate from, LocalDate to);

    List<StopTotals> stopTotals(UUID companyId, LocalDate from, LocalDate to, String zone);

    List<TenderTotals> tenderTotals(UUID companyId, LocalDate from, LocalDate to, OffsetDateTime now);

    List<TripTotals> tripTotals(UUID companyId, LocalDate from, LocalDate to);

    List<TripWeight> tripWeights(UUID companyId, LocalDate from, LocalDate to);

    List<TripRow> trips(UUID companyId, LocalDate from, LocalDate to, String carrierKey, String zone,
            int limit);
}
