package com.ebim.tms.planning.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The live fleet map's reads over planning's own tables (ADR-033): the trips on the road, with
 * their progress, open incidents and next stop, in one statement.
 *
 * <p>Bounded to {@code IN_TRANSIT} - the trips on the road and nothing else - and served by
 * {@code ix_trip_company_on_road} (V81). Every lateral below is one index probe per trip
 * ({@code ix_trip_stop_company_unresolved} for the next stop, {@code ix_trip_exception_trip} for
 * incidents), so a poll costs what the fleet on the road costs, not what the history costs. Names
 * that live in other modules (carrier, destination, driver, vehicle, position) are resolved by the
 * service through the ports, one batched call each.
 */
@Repository
public class LiveFleetQueries {

    /** A trip on the road, with what the map needs from planning's side. */
    public record OnRoadTrip(UUID tripId, String shipmentNumber, UUID carrierId, UUID vehicleId, UUID driverId,
            UUID planningRunId, OffsetDateTime actualDepartureAt, OffsetDateTime plannedDepartureAt,
            String dispatchPlate, String dispatchDriverName, int stopsTotal, int stopsDone, int openIncidents,
            NextStop nextStop) {
    }

    /** The first unresolved stop by sequence, or {@code null} when every stop is resolved. */
    public record NextStop(UUID stopId, int sequence, UUID destinationId, String executionStatus,
            LocalTime windowStart, LocalTime windowEnd, OffsetDateTime plannedEtaAt, String plannedEtaSource,
            OffsetDateTime actualArrivalAt) {
    }

    /** One stop of one trip, for the detail drawer and the simulator. */
    public record StopRow(UUID stopId, UUID tripId, int sequence, UUID destinationId, String executionStatus,
            LocalTime windowStart, LocalTime windowEnd, OffsetDateTime plannedEtaAt, OffsetDateTime actualArrivalAt,
            OffsetDateTime actualDepartureAt) {
    }

    private static final String ON_ROAD = """
            SELECT t.id, t.shipment_number, t.carrier_id, t.vehicle_id, t.driver_id, t.planning_run_id,
                   t.actual_departure_at, t.planned_departure_at,
                   x.vehicle_license_plate, x.driver_name,
                   coalesce(st.total, 0) AS stops_total,
                   coalesce(st.done, 0) AS stops_done,
                   (SELECT count(*) FROM tms.trip_exception e
                     WHERE e.trip_id = t.id AND e.company_id = t.company_id AND e.status = 'OPEN') AS open_incidents,
                   ns.id AS next_stop_id, ns.sequence AS next_sequence, ns.destination_id AS next_destination_id,
                   ns.execution_status AS next_status, ns.service_window_start AS next_window_start,
                   ns.service_window_end AS next_window_end, ns.eta_arrival_at AS next_eta_at,
                   ns.eta_source AS next_eta_source, ns.actual_arrival_at AS next_actual_arrival_at
            FROM tms.trip t
            LEFT JOIN LATERAL (
                SELECT count(*) AS total,
                       count(*) FILTER (WHERE s.execution_status IN ('COMPLETED', 'SKIPPED', 'FAILED')) AS done
                FROM tms.trip_stop s
                WHERE s.trip_id = t.id AND s.company_id = t.company_id
            ) st ON true
            LEFT JOIN LATERAL (
                SELECT xd.vehicle_license_plate, xd.driver_name
                FROM tms.external_dispatch xd
                WHERE xd.trip_id = t.id AND xd.company_id = t.company_id AND xd.superseded_at IS NULL
                ORDER BY xd.received_at DESC
                LIMIT 1
            ) x ON true
            LEFT JOIN LATERAL (
                SELECT s.id, s.sequence, s.destination_id, s.execution_status, s.service_window_start,
                       s.service_window_end, s.eta_arrival_at, s.eta_source, s.actual_arrival_at
                FROM tms.trip_stop s
                WHERE s.trip_id = t.id AND s.company_id = t.company_id
                  AND s.execution_status IN ('PENDING', 'ARRIVED', 'IN_SERVICE')
                ORDER BY s.sequence
                LIMIT 1
            ) ns ON true
            WHERE t.company_id = :companyId AND t.status = 'IN_TRANSIT'
            """;

    private final JdbcClient jdbc;

    public LiveFleetQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** This company's trips on the road, by shipment number, at most {@code limit}. */
    public List<OnRoadTrip> onRoad(UUID companyId, int limit) {
        return jdbc.sql(ON_ROAD + " ORDER BY t.shipment_number LIMIT :limit")
                .param("companyId", companyId)
                .param("limit", limit)
                .query((rs, n) -> map(rs))
                .list();
    }

    /** One trip on the road, or empty when it is not on the road (or not this company's). */
    public java.util.Optional<OnRoadTrip> onRoadTrip(UUID companyId, UUID tripId) {
        return jdbc.sql(ON_ROAD + " AND t.id = :tripId")
                .param("companyId", companyId)
                .param("tripId", tripId)
                .query((rs, n) -> map(rs))
                .optional();
    }

    /**
     * Cross-tenant, for the demo simulator's scheduled pass only (ADR-033 section 6): which
     * companies have a trip on the road. Runs on the owner connection of a scheduled thread, like
     * {@code TenderWaterfallRepository.findCompaniesWithDueWaterfalls}; the work itself then runs
     * bound to each company.
     */
    public List<UUID> companiesWithTripsOnRoad() {
        return jdbc.sql("SELECT DISTINCT company_id FROM tms.trip WHERE status = 'IN_TRANSIT'")
                .query((rs, n) -> rs.getObject("company_id", UUID.class))
                .list();
    }

    /** Every stop of the listed trips, by trip and sequence. */
    public List<StopRow> stopsOf(UUID companyId, java.util.Collection<UUID> tripIds) {
        if (tripIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                SELECT s.id, s.trip_id, s.sequence, s.destination_id, s.execution_status, s.service_window_start,
                       s.service_window_end, s.eta_arrival_at, s.actual_arrival_at, s.actual_departure_at
                FROM tms.trip_stop s
                WHERE s.company_id = :companyId AND s.trip_id IN (:tripIds)
                ORDER BY s.trip_id, s.sequence
                """)
                .param("companyId", companyId)
                .param("tripIds", tripIds)
                .query((rs, n) -> new StopRow(rs.getObject("id", UUID.class), rs.getObject("trip_id", UUID.class),
                        rs.getInt("sequence"), rs.getObject("destination_id", UUID.class),
                        rs.getString("execution_status"), rs.getObject("service_window_start", LocalTime.class),
                        rs.getObject("service_window_end", LocalTime.class),
                        rs.getObject("eta_arrival_at", OffsetDateTime.class),
                        rs.getObject("actual_arrival_at", OffsetDateTime.class),
                        rs.getObject("actual_departure_at", OffsetDateTime.class)))
                .list();
    }

    private static OnRoadTrip map(ResultSet rs) throws SQLException {
        UUID nextStopId = rs.getObject("next_stop_id", UUID.class);
        NextStop next = nextStopId == null ? null : new NextStop(nextStopId, rs.getInt("next_sequence"),
                rs.getObject("next_destination_id", UUID.class), rs.getString("next_status"),
                rs.getObject("next_window_start", LocalTime.class), rs.getObject("next_window_end", LocalTime.class),
                rs.getObject("next_eta_at", OffsetDateTime.class), rs.getString("next_eta_source"),
                rs.getObject("next_actual_arrival_at", OffsetDateTime.class));
        return new OnRoadTrip(rs.getObject("id", UUID.class), rs.getString("shipment_number"),
                rs.getObject("carrier_id", UUID.class), rs.getObject("vehicle_id", UUID.class),
                rs.getObject("driver_id", UUID.class), rs.getObject("planning_run_id", UUID.class),
                rs.getObject("actual_departure_at", OffsetDateTime.class),
                rs.getObject("planned_departure_at", OffsetDateTime.class),
                rs.getString("vehicle_license_plate"), rs.getString("driver_name"), rs.getInt("stops_total"),
                rs.getInt("stops_done"), rs.getInt("open_incidents"), next);
    }
}
