package com.ebim.tms.planning.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The punctuality history of a company's stops, and its open stops, over planning's own tables -
 * what the predictive delay risk (ADR-036) learns from and predicts for. Names that live in other
 * modules (carrier, vehicle type, destination, route zone) are resolved by the service through the
 * ports, one batched call each.
 *
 * <p>Who ran a trip is defined as in {@link CarrierScorecardQueries}: the vehicle's carrier, else the
 * carrier that accepted its tender ({@code accepted_carrier_id}); our own fleet otherwise.
 *
 * <p>Both statements are bounded by a {@code LIMIT} and by a planning-date range served by
 * {@code ix_trip_company_planning_date_status} (V25); each stop's predecessor is one probe on
 * {@code uq_trip_stop_trip_sequence}.
 */
@Repository
public class StopPunctualityQueries {

    /**
     * One stop of a trip, with the departure that precedes it: the previous stop's, or the trip's own
     * for the first stop - planned (the stamped ADR-011 schedule) and actual.
     */
    public record StopRow(UUID tripId, String shipmentNumber, String tripStatus, LocalDate planningDate,
            UUID routeId, UUID vehicleId, UUID carrierId, UUID stopId, int sequence, UUID destinationId,
            String executionStatus, LocalTime windowStart, LocalTime windowEnd, OffsetDateTime etaArrivalAt,
            OffsetDateTime etaDepartureAt, OffsetDateTime actualArrivalAt, OffsetDateTime actualDepartureAt,
            OffsetDateTime previousPlannedDepartureAt, OffsetDateTime previousActualDepartureAt,
            OffsetDateTime tripPlannedDepartureAt, OffsetDateTime tripActualDepartureAt, int incidents) {
    }

    private static final String SELECT_STOPS = """
            SELECT t.id AS trip_id, t.shipment_number, t.status AS trip_status, t.planning_date, t.route_id,
                   t.vehicle_id, COALESCE(t.carrier_id, t.accepted_carrier_id) AS carrier_id,
                   t.planned_departure_at AS trip_planned_departure_at,
                   t.actual_departure_at AS trip_actual_departure_at,
                   s.id AS stop_id, s.sequence, s.destination_id, s.execution_status, s.service_window_start,
                   s.service_window_end, s.eta_arrival_at, s.eta_departure_at, s.actual_arrival_at,
                   s.actual_departure_at,
                   CASE WHEN p.id IS NULL THEN t.planned_departure_at ELSE p.eta_departure_at END
                       AS previous_planned_departure_at,
                   CASE WHEN p.id IS NULL THEN t.actual_departure_at ELSE p.actual_departure_at END
                       AS previous_actual_departure_at,
            """;

    private static final String FROM_STOPS = """
              FROM tms.trip t
              JOIN tms.trip_stop s ON s.trip_id = t.id AND s.company_id = t.company_id
              LEFT JOIN LATERAL (
                  SELECT q.id, q.eta_departure_at, q.actual_departure_at
                    FROM tms.trip_stop q
                   WHERE q.trip_id = s.trip_id AND q.company_id = s.company_id AND q.sequence < s.sequence
                   ORDER BY q.sequence DESC
                   LIMIT 1
              ) p ON true
            """;

    /**
     * Served stops: a window and a recorded arrival, on trips that ran. {@code incidents} counts the
     * trip's incidents that were open when the vehicle arrived - reported before, not yet resolved.
     */
    private static final String SERVED = SELECT_STOPS + """
                   (SELECT count(*) FROM tms.trip_exception e
                     WHERE e.trip_id = t.id AND e.company_id = t.company_id
                       AND e.reported_at < s.actual_arrival_at
                       AND (e.resolved_at IS NULL OR e.resolved_at > s.actual_arrival_at)) AS incidents
            """ + FROM_STOPS + """
             WHERE t.company_id = :companyId
               AND t.planning_date BETWEEN :from AND :to
               AND t.status IN ('IN_TRANSIT', 'COMPLETED')
               AND s.actual_arrival_at IS NOT NULL
               AND s.service_window_end IS NOT NULL
             ORDER BY t.planning_date DESC, t.id, s.sequence
             LIMIT :limit
            """;

    /**
     * Every stop of the trips of a day that are still ahead (confirmed, ready, on the road) and,
     * when asked, of every trip on the road whatever its date. {@code incidents} counts the
     * incidents open now.
     */
    private static final String OPEN = SELECT_STOPS + """
                   (SELECT count(*) FROM tms.trip_exception e
                     WHERE e.trip_id = t.id AND e.company_id = t.company_id AND e.status = 'OPEN') AS incidents
            """ + FROM_STOPS + """
             WHERE t.company_id = :companyId
               AND ((t.planning_date = :date AND t.status IN ('CONFIRMED', 'READY_FOR_DISPATCH', 'IN_TRANSIT'))
                    OR (:includeOnRoad AND t.status = 'IN_TRANSIT'))
             ORDER BY t.shipment_number, t.id, s.sequence
             LIMIT :limit
            """;

    private final JdbcClient jdbc;

    public StopPunctualityQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Served stops of trips planned between {@code from} and {@code to}, newest days first, at most {@code limit}. */
    public List<StopRow> served(UUID companyId, LocalDate from, LocalDate to, int limit) {
        return jdbc.sql(SERVED)
                .param("companyId", companyId)
                .param("from", from)
                .param("to", to)
                .param("limit", limit)
                .query((rs, n) -> map(rs))
                .list();
    }

    /** The stops of the day's trips still ahead (and of every trip on the road when asked), at most {@code limit}. */
    public List<StopRow> open(UUID companyId, LocalDate date, boolean includeOnRoad, int limit) {
        return jdbc.sql(OPEN)
                .param("companyId", companyId)
                .param("date", date)
                .param("includeOnRoad", includeOnRoad)
                .param("limit", limit)
                .query((rs, n) -> map(rs))
                .list();
    }

    /**
     * Cross-tenant, for the scheduled fit only (ADR-036 section 4): which companies ran trips since
     * {@code since}. Runs on the owner connection of a scheduled thread, like
     * {@link LiveFleetQueries#companiesWithTripsOnRoad}; the fit itself then runs bound to each
     * company.
     */
    public List<UUID> companiesWithTripsRunSince(LocalDate since) {
        return jdbc.sql("""
                SELECT DISTINCT company_id FROM tms.trip
                 WHERE status IN ('IN_TRANSIT', 'COMPLETED') AND planning_date >= :since
                """)
                .param("since", since)
                .query((rs, n) -> rs.getObject("company_id", UUID.class))
                .list();
    }

    private static StopRow map(ResultSet rs) throws SQLException {
        return new StopRow(rs.getObject("trip_id", UUID.class), rs.getString("shipment_number"),
                rs.getString("trip_status"), rs.getObject("planning_date", LocalDate.class),
                rs.getObject("route_id", UUID.class), rs.getObject("vehicle_id", UUID.class),
                rs.getObject("carrier_id", UUID.class), rs.getObject("stop_id", UUID.class), rs.getInt("sequence"),
                rs.getObject("destination_id", UUID.class), rs.getString("execution_status"),
                rs.getObject("service_window_start", LocalTime.class),
                rs.getObject("service_window_end", LocalTime.class),
                rs.getObject("eta_arrival_at", OffsetDateTime.class),
                rs.getObject("eta_departure_at", OffsetDateTime.class),
                rs.getObject("actual_arrival_at", OffsetDateTime.class),
                rs.getObject("actual_departure_at", OffsetDateTime.class),
                rs.getObject("previous_planned_departure_at", OffsetDateTime.class),
                rs.getObject("previous_actual_departure_at", OffsetDateTime.class),
                rs.getObject("trip_planned_departure_at", OffsetDateTime.class),
                rs.getObject("trip_actual_departure_at", OffsetDateTime.class), rs.getInt("incidents"));
    }
}
