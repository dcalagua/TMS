package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.shared.reference.GeoPoint;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The execution review's reads and writes (ADR-047, V99), in plain SQL over planning's own tables -
 * trips, stops, timeline events and the two review tables. Names of carriers, drivers and places are
 * resolved by the service through the {@code shared.reference} ports.
 *
 * <p>Every statement names the company; RLS (V99) narrows the same statements again, and keeps carrier
 * sessions out of the review tables entirely.
 */
@Repository
public class ExecutionReviewStore {

    private final JdbcClient jdbc;

    public ExecutionReviewStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // -----------------------------------------------------------------------------------------
    // Inputs
    // -----------------------------------------------------------------------------------------

    /** Where the phone was when «Llegué» was pressed at each stop of the trip (V75), the latest per stop. */
    public Map<UUID, GeoPoint> arrivalPositions(UUID companyId, UUID tripId) {
        Map<UUID, GeoPoint> byStop = new HashMap<>();
        jdbc.sql("""
                SELECT DISTINCT ON (e.trip_stop_id) e.trip_stop_id, e.latitude, e.longitude
                FROM tms.transport_event e
                WHERE e.company_id = :companyId AND e.trip_id = :tripId AND e.event_type = 'ARRIVED_AT_STOP'
                  AND e.trip_stop_id IS NOT NULL AND e.latitude IS NOT NULL AND e.longitude IS NOT NULL
                ORDER BY e.trip_stop_id, e.event_time DESC
                """)
                .param("companyId", companyId).param("tripId", tripId)
                .query((rs, row) -> Map.entry(rs.getObject("trip_stop_id", UUID.class),
                        GeoPoint.of(rs.getBigDecimal("latitude"), rs.getBigDecimal("longitude"))))
                .list()
                .forEach(entry -> byStop.put(entry.getKey(), entry.getValue()));
        return byStop;
    }

    // -----------------------------------------------------------------------------------------
    // The stored review
    // -----------------------------------------------------------------------------------------

    public record ReviewRow(UUID tripId, String tripStatus, String gpsQuality, int positionCount,
            BigDecimal coveragePct, Integer largestGapMinutes, BigDecimal plannedKm, BigDecimal drivenKm,
            int findingCount, int analysisVersion, OffsetDateTime analyzedAt) {
    }

    public record FindingRow(UUID id, UUID tripId, UUID tripStopId, Integer stopSequence, UUID locationId,
            String type, String severity, OffsetDateTime startedAt, OffsetDateTime endedAt,
            BigDecimal durationMinutes, BigDecimal latitude, BigDecimal longitude, Integer distanceM,
            BigDecimal expectedMinutes, BigDecimal actualMinutes, String detail, String shipmentNumber,
            UUID carrierId, UUID driverId) {
    }

    /** A finding to write; {@code detail} already serialised. */
    public record NewFinding(UUID tripStopId, UUID locationId, String type, String severity, OffsetDateTime startedAt,
            OffsetDateTime endedAt, BigDecimal durationMinutes, BigDecimal latitude, BigDecimal longitude,
            Integer distanceM, BigDecimal expectedMinutes, BigDecimal actualMinutes, String detail) {
    }

    /** Replaces the trip's review and its findings as a whole, in the caller's transaction. */
    public void replace(UUID companyId, ReviewRow review, List<NewFinding> findings) {
        jdbc.sql("DELETE FROM tms.trip_execution_finding WHERE company_id = :companyId AND trip_id = :tripId")
                .param("companyId", companyId).param("tripId", review.tripId()).update();
        jdbc.sql("DELETE FROM tms.trip_execution_review WHERE company_id = :companyId AND trip_id = :tripId")
                .param("companyId", companyId).param("tripId", review.tripId()).update();
        jdbc.sql("""
                INSERT INTO tms.trip_execution_review (trip_id, company_id, trip_status, gps_quality, position_count,
                    coverage_pct, largest_gap_minutes, planned_km, driven_km, finding_count, analysis_version,
                    analyzed_at)
                VALUES (:tripId, :companyId, :tripStatus, :gpsQuality, :positionCount, :coveragePct, :largestGap,
                    :plannedKm, :drivenKm, :findingCount, :version, :analyzedAt)
                """)
                .param("tripId", review.tripId()).param("companyId", companyId)
                .param("tripStatus", review.tripStatus()).param("gpsQuality", review.gpsQuality())
                .param("positionCount", review.positionCount()).param("coveragePct", review.coveragePct())
                .param("largestGap", review.largestGapMinutes()).param("plannedKm", review.plannedKm())
                .param("drivenKm", review.drivenKm()).param("findingCount", review.findingCount())
                .param("version", review.analysisVersion()).param("analyzedAt", review.analyzedAt())
                .update();
        for (NewFinding finding : findings) {
            jdbc.sql("""
                    INSERT INTO tms.trip_execution_finding (company_id, trip_id, trip_stop_id, location_id,
                        finding_type, severity, started_at, ended_at, duration_minutes, latitude, longitude,
                        distance_m, expected_minutes, actual_minutes, detail)
                    VALUES (:companyId, :tripId, :stopId, :locationId, :type, :severity, :startedAt, :endedAt,
                        :duration, :latitude, :longitude, :distance, :expected, :actual, :detail)
                    """)
                    .param("companyId", companyId).param("tripId", review.tripId())
                    .param("stopId", finding.tripStopId()).param("locationId", finding.locationId())
                    .param("type", finding.type()).param("severity", finding.severity())
                    .param("startedAt", finding.startedAt()).param("endedAt", finding.endedAt())
                    .param("duration", finding.durationMinutes()).param("latitude", finding.latitude())
                    .param("longitude", finding.longitude()).param("distance", finding.distanceM())
                    .param("expected", finding.expectedMinutes()).param("actual", finding.actualMinutes())
                    .param("detail", finding.detail())
                    .update();
        }
    }

    public Optional<ReviewRow> review(UUID companyId, UUID tripId) {
        return jdbc.sql("""
                SELECT trip_id, trip_status, gps_quality, position_count, coverage_pct, largest_gap_minutes,
                       planned_km, driven_km, finding_count, analysis_version, analyzed_at
                FROM tms.trip_execution_review WHERE company_id = :companyId AND trip_id = :tripId
                """)
                .param("companyId", companyId).param("tripId", tripId)
                .query((rs, row) -> new ReviewRow(rs.getObject("trip_id", UUID.class), rs.getString("trip_status"),
                        rs.getString("gps_quality"), rs.getInt("position_count"), rs.getBigDecimal("coverage_pct"),
                        (Integer) rs.getObject("largest_gap_minutes"), rs.getBigDecimal("planned_km"),
                        rs.getBigDecimal("driven_km"), rs.getInt("finding_count"), rs.getInt("analysis_version"),
                        rs.getObject("analyzed_at", OffsetDateTime.class)))
                .optional();
    }

    private static final String FINDING_COLUMNS = """
            SELECT f.id, f.trip_id, f.trip_stop_id, s.sequence AS stop_sequence, f.location_id, f.finding_type,
                   f.severity, f.started_at, f.ended_at, f.duration_minutes, f.latitude, f.longitude, f.distance_m,
                   f.expected_minutes, f.actual_minutes, f.detail, t.shipment_number, t.carrier_id, t.driver_id
            FROM tms.trip_execution_finding f
            JOIN tms.trip t ON t.id = f.trip_id AND t.company_id = f.company_id
            LEFT JOIN tms.trip_stop s ON s.id = f.trip_stop_id AND s.company_id = f.company_id
            """;

    public List<FindingRow> findingsOf(UUID companyId, UUID tripId) {
        return jdbc.sql(FINDING_COLUMNS + " WHERE f.company_id = :companyId AND f.trip_id = :tripId"
                        + " ORDER BY f.started_at, f.finding_type")
                .param("companyId", companyId).param("tripId", tripId)
                .query(ExecutionReviewStore::finding)
                .list();
    }

    // -----------------------------------------------------------------------------------------
    // Reports
    // -----------------------------------------------------------------------------------------

    /** The report's filter, resolved: instants in the company's zone; null fields do not filter. */
    public record Filter(UUID companyId, OffsetDateTime from, OffsetDateTime before, String type, UUID carrierId,
            UUID driverId, UUID locationId) {
    }

    public List<FindingRow> findingsPage(Filter filter, int limit, long offset) {
        Map<String, Object> params = new LinkedHashMap<>();
        String where = findingWhere(filter, params);
        params.put("limit", limit);
        params.put("offset", offset);
        return jdbc.sql(FINDING_COLUMNS + where
                        + " ORDER BY f.started_at DESC, t.shipment_number, f.finding_type LIMIT :limit OFFSET :offset")
                .params(params)
                .query(ExecutionReviewStore::finding)
                .list();
    }

    public long findingsCount(Filter filter) {
        Map<String, Object> params = new LinkedHashMap<>();
        String where = findingWhere(filter, params);
        return jdbc.sql("SELECT count(*) FROM tms.trip_execution_finding f"
                        + " JOIN tms.trip t ON t.id = f.trip_id AND t.company_id = f.company_id" + where)
                .params(params).query(Long.class).single();
    }

    private static String findingWhere(Filter filter, Map<String, Object> params) {
        StringBuilder where = new StringBuilder(" WHERE f.company_id = :companyId"
                + " AND t.actual_departure_at >= :from AND t.actual_departure_at < :before");
        params.put("companyId", filter.companyId());
        params.put("from", filter.from());
        params.put("before", filter.before());
        if (filter.type() != null) {
            where.append(" AND f.finding_type = :type");
            params.put("type", filter.type());
        }
        if (filter.carrierId() != null) {
            where.append(" AND t.carrier_id = :carrierId");
            params.put("carrierId", filter.carrierId());
        }
        if (filter.driverId() != null) {
            where.append(" AND t.driver_id = :driverId");
            params.put("driverId", filter.driverId());
        }
        if (filter.locationId() != null) {
            where.append(" AND f.location_id = :locationId");
            params.put("locationId", filter.locationId());
        }
        return where.toString();
    }

    /** Trips that left in the window, per carrier or driver: how many, how many reviewed, how many with findings. */
    public record TripTotals(UUID keyId, long trips, long reviewedTrips, long tripsWithFindings) {
    }

    /** Findings of the window per carrier or driver and type, with the minutes they cost. */
    public record TypeTotals(UUID keyId, String type, long count, BigDecimal minutesLost) {
    }

    public List<TripTotals> tripTotals(UUID companyId, OffsetDateTime from, OffsetDateTime before, boolean byDriver) {
        String key = byDriver ? "t.driver_id" : "t.carrier_id";
        return jdbc.sql("SELECT " + key + " AS key_id, count(*) AS trips, count(r.trip_id) AS reviewed,"
                        + " count(*) FILTER (WHERE r.finding_count > 0) AS with_findings"
                        + " FROM tms.trip t LEFT JOIN tms.trip_execution_review r"
                        + " ON r.trip_id = t.id AND r.company_id = t.company_id"
                        + " WHERE t.company_id = :companyId AND t.status IN ('IN_TRANSIT', 'COMPLETED')"
                        + " AND t.actual_departure_at >= :from AND t.actual_departure_at < :before"
                        + " GROUP BY " + key)
                .param("companyId", companyId).param("from", from).param("before", before)
                .query((rs, row) -> new TripTotals(rs.getObject("key_id", UUID.class), rs.getLong("trips"),
                        rs.getLong("reviewed"), rs.getLong("with_findings")))
                .list();
    }

    public List<TypeTotals> typeTotals(UUID companyId, OffsetDateTime from, OffsetDateTime before, boolean byDriver) {
        String key = byDriver ? "t.driver_id" : "t.carrier_id";
        return jdbc.sql("SELECT " + key + " AS key_id, f.finding_type, count(*) AS findings,"
                        + " coalesce(sum(CASE"
                        + "   WHEN f.finding_type = 'CUSTOMER_WAIT' THEN greatest(f.actual_minutes - f.expected_minutes, 0)"
                        + "   WHEN f.finding_type IN ('LONG_STOP', 'SLOW_MOVEMENT', 'DEPOT_DELAY') THEN f.duration_minutes"
                        + "   ELSE 0 END), 0) AS minutes_lost"
                        + " FROM tms.trip_execution_finding f"
                        + " JOIN tms.trip t ON t.id = f.trip_id AND t.company_id = f.company_id"
                        + " WHERE f.company_id = :companyId"
                        + " AND t.actual_departure_at >= :from AND t.actual_departure_at < :before"
                        + " GROUP BY " + key + ", f.finding_type")
                .param("companyId", companyId).param("from", from).param("before", before)
                .query((rs, row) -> new TypeTotals(rs.getObject("key_id", UUID.class), rs.getString("finding_type"),
                        rs.getLong("findings"), rs.getBigDecimal("minutes_lost")))
                .list();
    }

    /** One visit to a destination: when, how long, and where the phone was at «Llegué». */
    public record Visit(UUID locationId, OffsetDateTime arrivedAt, OffsetDateTime departedAt, BigDecimal latitude,
            BigDecimal longitude) {
    }

    public static final int MAX_VISITS = 50_000;

    public List<Visit> visits(UUID companyId, OffsetDateTime from, OffsetDateTime before) {
        return jdbc.sql("""
                SELECT s.destination_id, s.actual_arrival_at, s.actual_departure_at, e.latitude, e.longitude
                FROM tms.trip_stop s
                LEFT JOIN LATERAL (
                    SELECT ev.latitude, ev.longitude FROM tms.transport_event ev
                    WHERE ev.company_id = s.company_id AND ev.trip_id = s.trip_id AND ev.trip_stop_id = s.id
                      AND ev.event_type = 'ARRIVED_AT_STOP' AND ev.latitude IS NOT NULL AND ev.longitude IS NOT NULL
                    ORDER BY ev.event_time DESC
                    LIMIT 1
                ) e ON true
                WHERE s.company_id = :companyId AND s.actual_arrival_at >= :from AND s.actual_arrival_at < :before
                ORDER BY s.actual_arrival_at
                LIMIT :limit
                """)
                .param("companyId", companyId).param("from", from).param("before", before).param("limit", MAX_VISITS)
                .query((rs, row) -> new Visit(rs.getObject("destination_id", UUID.class),
                        rs.getObject("actual_arrival_at", OffsetDateTime.class),
                        rs.getObject("actual_departure_at", OffsetDateTime.class), rs.getBigDecimal("latitude"),
                        rs.getBigDecimal("longitude")))
                .list();
    }

    // -----------------------------------------------------------------------------------------
    // The background review
    // -----------------------------------------------------------------------------------------

    private static final String TO_REVIEW = """
            FROM tms.trip t
            LEFT JOIN tms.trip_execution_review r ON r.trip_id = t.id AND r.company_id = t.company_id
            WHERE t.status = 'COMPLETED' AND t.actual_completion_at >= :since
              AND (r.trip_id IS NULL OR r.analyzed_at < t.actual_completion_at OR r.analysis_version < :version)
            """;

    /** The one cross-tenant question, asked on the owner connection: which companies have trips to review. */
    public List<UUID> companiesWithTripsToReview(OffsetDateTime since, int version) {
        return jdbc.sql("SELECT DISTINCT t.company_id " + TO_REVIEW)
                .param("since", since).param("version", version)
                .query((rs, row) -> rs.getObject(1, UUID.class))
                .list();
    }

    public List<UUID> tripsToReview(UUID companyId, OffsetDateTime since, int version, int limit) {
        return jdbc.sql("SELECT t.id " + TO_REVIEW + " AND t.company_id = :companyId"
                        + " ORDER BY t.actual_completion_at LIMIT :limit")
                .param("since", since).param("version", version).param("companyId", companyId).param("limit", limit)
                .query((rs, row) -> rs.getObject(1, UUID.class))
                .list();
    }

    private static FindingRow finding(ResultSet rs, int row) throws SQLException {
        return new FindingRow(rs.getObject("id", UUID.class), rs.getObject("trip_id", UUID.class),
                rs.getObject("trip_stop_id", UUID.class), (Integer) rs.getObject("stop_sequence"),
                rs.getObject("location_id", UUID.class), rs.getString("finding_type"), rs.getString("severity"),
                rs.getObject("started_at", OffsetDateTime.class), rs.getObject("ended_at", OffsetDateTime.class),
                rs.getBigDecimal("duration_minutes"), rs.getBigDecimal("latitude"), rs.getBigDecimal("longitude"),
                (Integer) rs.getObject("distance_m"), rs.getBigDecimal("expected_minutes"),
                rs.getBigDecimal("actual_minutes"), rs.getString("detail"), rs.getString("shipment_number"),
                rs.getObject("carrier_id", UUID.class), rs.getObject("driver_id", UUID.class));
    }
}
