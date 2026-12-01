package com.ebim.tms.planning.infrastructure;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The driver scorecard's reads (ADR-041 section 2), in plain SQL - the carrier scorecard's discipline
 * ({@link CarrierScorecardQueries}) per driver: one grouped statement per family, never one per driver,
 * over planning's own tables. The customer's ratings come through {@code DeliverySurveyLookupPort}, the
 * driven kilometres through {@code LatestPositionPort} and the cash-on-delivery figures through
 * {@link CodCollectionStore#tripRows}.
 *
 * <p><b>Whose trip it is</b>: {@code trip.driver_id} as it stands - the driver who drove it. A trip with no
 * driver is nobody's and is not counted. Cancelled trips are left out of everything. The range is on
 * {@code trip.planning_date}, both ends inclusive, as every report.
 */
@Repository
public class DriverScorecardQueries {

    static final String SCOPED_TRIPS = """
            WITH scoped AS (
                SELECT t.id, t.shipment_number, t.status, t.planning_date, t.driver_id,
                       COALESCE(t.carrier_id, t.accepted_carrier_id) AS carrier_id, t.sequence_result_km
                  FROM tms.trip t
                 WHERE t.company_id = :companyId
                   AND t.planning_date BETWEEN :from AND :to
                   AND t.status <> 'CANCELLED'
                   AND t.driver_id IS NOT NULL
                   AND (CAST(:driverId AS uuid) IS NULL OR t.driver_id = CAST(:driverId AS uuid))
            )
            """;

    private final JdbcClient jdbc;

    public DriverScorecardQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** One trip of a driver, with what the per-trip statements need. */
    public record ScopedTrip(UUID tripId, String shipmentNumber, String status, LocalDate planningDate,
            UUID driverId, UUID carrierId, BigDecimal plannedKm) {
    }

    public List<ScopedTrip> trips(UUID companyId, LocalDate from, LocalDate to, UUID driverId) {
        return jdbc.sql(SCOPED_TRIPS + """
                SELECT id, shipment_number, status, planning_date, driver_id, carrier_id, sequence_result_km
                  FROM scoped
                 ORDER BY planning_date DESC, shipment_number DESC
                """)
                .param("companyId", companyId).param("from", from).param("to", to).param("driverId", driverId)
                .query((rs, n) -> new ScopedTrip(rs.getObject("id", UUID.class), rs.getString("shipment_number"),
                        rs.getString("status"), rs.getObject("planning_date", LocalDate.class),
                        rs.getObject("driver_id", UUID.class), rs.getObject("carrier_id", UUID.class),
                        rs.getBigDecimal("sequence_result_km")))
                .list();
    }

    /**
     * Arrivals per trip, judged as the carrier scorecard judges a window: the window resolved on the trip's
     * date in the company's zone. {@code onTime} is "not after the window's end"; {@code inWindow} also
     * excludes an arrival before its start.
     */
    public record StopTotals(UUID tripId, long stops, long measured, long onTime, long inWindow) {
    }

    public List<StopTotals> stopTotals(UUID companyId, LocalDate from, LocalDate to, UUID driverId, String zone) {
        return jdbc.sql(SCOPED_TRIPS + """
                SELECT sc.id AS trip_id,
                       COUNT(*) AS stops,
                       COUNT(*) FILTER (WHERE s.actual_arrival_at IS NOT NULL
                                          AND s.service_window_end IS NOT NULL) AS measured,
                       COUNT(*) FILTER (WHERE s.actual_arrival_at IS NOT NULL
                                          AND s.service_window_end IS NOT NULL
                                          AND s.actual_arrival_at <=
                                              ((sc.planning_date + s.service_window_end)
                                                  AT TIME ZONE CAST(:zone AS text))) AS on_time,
                       COUNT(*) FILTER (WHERE s.actual_arrival_at IS NOT NULL
                                          AND s.service_window_end IS NOT NULL
                                          AND s.actual_arrival_at <=
                                              ((sc.planning_date + s.service_window_end)
                                                  AT TIME ZONE CAST(:zone AS text))
                                          AND (s.service_window_start IS NULL
                                               OR s.actual_arrival_at >=
                                                  ((sc.planning_date + s.service_window_start)
                                                      AT TIME ZONE CAST(:zone AS text)))) AS in_window
                  FROM scoped sc
                  JOIN tms.trip_stop s ON s.trip_id = sc.id AND s.company_id = :companyId
                 GROUP BY sc.id
                """)
                .param("companyId", companyId).param("from", from).param("to", to).param("driverId", driverId)
                .param("zone", zone)
                .query((rs, n) -> new StopTotals(rs.getObject("trip_id", UUID.class), rs.getLong("stops"),
                        rs.getLong("measured"), rs.getLong("on_time"), rs.getLong("in_window")))
                .list();
    }

    /**
     * Delivery outcomes and proof per trip. {@code failed} is REJECTED and FAILED; NOT_ATTEMPTED stays
     * apart. A handover (DELIVERED or PARTIAL) is complete when it carries a photo and a signature.
     */
    public record DeliveryTotals(UUID tripId, long deliveries, long delivered, long partial, long failed,
            long notAttempted, long handovers, long withPhoto, long withSignature, long complete) {
    }

    public List<DeliveryTotals> deliveryTotals(UUID companyId, LocalDate from, LocalDate to, UUID driverId) {
        return jdbc.sql(SCOPED_TRIPS + """
                , proof AS (
                    SELECT d.trip_id, d.result,
                           EXISTS (SELECT 1 FROM tms.delivery_evidence e
                                    WHERE e.order_delivery_id = d.id AND e.company_id = :companyId
                                      AND e.evidence_type = 'PHOTO') AS has_photo,
                           EXISTS (SELECT 1 FROM tms.delivery_evidence e
                                    WHERE e.order_delivery_id = d.id AND e.company_id = :companyId
                                      AND e.evidence_type = 'SIGNATURE') AS has_signature
                      FROM scoped sc
                      JOIN tms.order_delivery d ON d.trip_id = sc.id AND d.company_id = :companyId
                )
                SELECT trip_id,
                       COUNT(*)                                                   AS deliveries,
                       COUNT(*) FILTER (WHERE result = 'DELIVERED')               AS delivered,
                       COUNT(*) FILTER (WHERE result = 'PARTIAL')                 AS partial,
                       COUNT(*) FILTER (WHERE result IN ('REJECTED', 'FAILED'))   AS failed,
                       COUNT(*) FILTER (WHERE result = 'NOT_ATTEMPTED')           AS not_attempted,
                       COUNT(*) FILTER (WHERE result IN ('DELIVERED', 'PARTIAL')) AS handovers,
                       COUNT(*) FILTER (WHERE result IN ('DELIVERED', 'PARTIAL') AND has_photo) AS with_photo,
                       COUNT(*) FILTER (WHERE result IN ('DELIVERED', 'PARTIAL') AND has_signature) AS with_signature,
                       COUNT(*) FILTER (WHERE result IN ('DELIVERED', 'PARTIAL') AND has_photo
                                          AND has_signature)                      AS complete
                  FROM proof
                 GROUP BY trip_id
                """)
                .param("companyId", companyId).param("from", from).param("to", to).param("driverId", driverId)
                .query((rs, n) -> new DeliveryTotals(rs.getObject("trip_id", UUID.class), rs.getLong("deliveries"),
                        rs.getLong("delivered"), rs.getLong("partial"), rs.getLong("failed"),
                        rs.getLong("not_attempted"), rs.getLong("handovers"), rs.getLong("with_photo"),
                        rs.getLong("with_signature"), rs.getLong("complete")))
                .list();
    }

    /** Why stops failed: the exception type of every incident opened on a stop that ended FAILED. */
    public record FailureReason(UUID driverId, String reason, long count) {
    }

    public List<FailureReason> failureReasons(UUID companyId, LocalDate from, LocalDate to, UUID driverId) {
        return jdbc.sql(SCOPED_TRIPS + """
                SELECT sc.driver_id, e.exception_type, COUNT(*) AS occurrences
                  FROM scoped sc
                  JOIN tms.trip_exception e ON e.trip_id = sc.id AND e.company_id = :companyId
                  JOIN tms.trip_stop s ON s.id = e.trip_stop_id AND s.company_id = :companyId
                 WHERE s.execution_status = 'FAILED'
                 GROUP BY sc.driver_id, e.exception_type
                 ORDER BY occurrences DESC
                """)
                .param("companyId", companyId).param("from", from).param("to", to).param("driverId", driverId)
                .query((rs, n) -> new FailureReason(rs.getObject("driver_id", UUID.class),
                        rs.getString("exception_type"), rs.getLong("occurrences")))
                .list();
    }

    /** The driver's load check (V82) of each trip that has one, and how many discrepancy lines it carried. */
    public record LoadCheck(UUID tripId, boolean withDiscrepancies, long lines) {
    }

    public List<LoadCheck> loadChecks(UUID companyId, LocalDate from, LocalDate to, UUID driverId) {
        return jdbc.sql(SCOPED_TRIPS + """
                SELECT c.trip_id, c.outcome,
                       (SELECT COUNT(*) FROM tms.trip_load_check_line l
                         WHERE l.load_check_id = c.id AND l.company_id = :companyId) AS lines
                  FROM scoped sc
                  JOIN tms.trip_load_check c ON c.trip_id = sc.id AND c.company_id = :companyId
                """)
                .param("companyId", companyId).param("from", from).param("to", to).param("driverId", driverId)
                .query((rs, n) -> new LoadCheck(rs.getObject("trip_id", UUID.class),
                        "WITH_DISCREPANCIES".equals(rs.getString("outcome")), rs.getLong("lines")))
                .list();
    }

    /** The orders each trip handed over, for the customer's ratings of them. */
    public record HandedOverOrder(UUID tripId, UUID orderId) {
    }

    public List<HandedOverOrder> handedOverOrders(UUID companyId, LocalDate from, LocalDate to, UUID driverId) {
        return jdbc.sql(SCOPED_TRIPS + """
                SELECT d.trip_id, d.order_id
                  FROM scoped sc
                  JOIN tms.order_delivery d ON d.trip_id = sc.id AND d.company_id = :companyId
                 WHERE d.result IN ('DELIVERED', 'PARTIAL')
                """)
                .param("companyId", companyId).param("from", from).param("to", to).param("driverId", driverId)
                .query((rs, n) -> new HandedOverOrder(rs.getObject("trip_id", UUID.class),
                        rs.getObject("order_id", UUID.class)))
                .list();
    }
}
