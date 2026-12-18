package com.ebim.tms.planning.application.port;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The driver scorecard's reads (ADR-041). Implemented in {@code infrastructure} over JDBC. */
public interface DriverScorecardQueriesPort {

    /** One trip of a driver, with what the per-trip statements need. */
    record ScopedTrip(UUID tripId, String shipmentNumber, String status, LocalDate planningDate,
            UUID driverId, UUID carrierId, BigDecimal plannedKm) {
    }

    /**
     * Arrivals per trip, judged as the carrier scorecard judges a window: the window resolved on the trip's
     * date in the company's zone. {@code onTime} is "not after the window's end"; {@code inWindow} also
     * excludes an arrival before its start.
     */
    record StopTotals(UUID tripId, long stops, long measured, long onTime, long inWindow) {
    }

    /**
     * Delivery outcomes and proof per trip. {@code failed} is REJECTED and FAILED; NOT_ATTEMPTED stays
     * apart. A handover (DELIVERED or PARTIAL) is complete when it carries a photo and a signature.
     */
    record DeliveryTotals(UUID tripId, long deliveries, long delivered, long partial, long failed,
            long notAttempted, long handovers, long withPhoto, long withSignature, long complete) {
    }

    /** Why stops failed: the exception type of every incident opened on a stop that ended FAILED. */
    record FailureReason(UUID driverId, String reason, long count) {
    }

    /** The driver's load check (V82) of each trip that has one, and how many discrepancy lines it carried. */
    record LoadCheck(UUID tripId, boolean withDiscrepancies, long lines) {
    }

    /** The orders each trip handed over, for the customer's ratings of them. */
    record HandedOverOrder(UUID tripId, UUID orderId) {
    }

    List<DeliveryTotals> deliveryTotals(UUID companyId, LocalDate from, LocalDate to, UUID driverId);

    List<FailureReason> failureReasons(UUID companyId, LocalDate from, LocalDate to, UUID driverId);

    List<HandedOverOrder> handedOverOrders(UUID companyId, LocalDate from, LocalDate to, UUID driverId);

    List<LoadCheck> loadChecks(UUID companyId, LocalDate from, LocalDate to, UUID driverId);

    List<StopTotals> stopTotals(UUID companyId, LocalDate from, LocalDate to, UUID driverId, String zone);

    List<ScopedTrip> trips(UUID companyId, LocalDate from, LocalDate to, UUID driverId);
}
