package com.ebim.tms.tracking.infrastructure;

import com.ebim.tms.shared.reference.LatestPositionPort;
import com.ebim.tms.shared.reference.ReportedPosition;
import com.ebim.tms.tracking.domain.TrackingPosition;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The live fleet map's read of {@code tms.tracking_position} (ADR-033).
 *
 * <p><b>One probe per trip, not a scan per trip.</b> "The newest row of each trip" written as
 * {@code DISTINCT ON (trip_id)} reads every retained position of every listed trip from the index
 * before keeping one - at a minute's sampling and a day's retention, ~1,400 entries per vehicle on
 * every poll. The {@code LATERAL ... LIMIT 1} below instead descends
 * {@code ix_tracking_position_trip_recent (company_id, trip_id, occurred_at DESC)} once per trip
 * and stops at the first entry, so a poll costs what the fleet on the road costs.
 */
@Component
class LatestPositionAdapter implements LatestPositionPort {

    /** A poll lists the trips on the road; this bounds one statement if a caller ever passes more. */
    static final int MAX_TRIPS = 2000;

    private final JdbcClient jdbc;
    private final TrackingPositionRepository positions;

    LatestPositionAdapter(JdbcClient jdbc, TrackingPositionRepository positions) {
        this.jdbc = jdbc;
        this.positions = positions;
    }

    @Override
    public Map<UUID, ReportedPosition> latestByTrip(UUID companyId, Collection<UUID> tripIds) {
        if (tripIds == null || tripIds.isEmpty()) {
            return Map.of();
        }
        List<UUID> wanted = new ArrayList<>(new LinkedHashSet<>(tripIds));
        if (wanted.size() > MAX_TRIPS) {
            wanted = wanted.subList(0, MAX_TRIPS);
        }
        Map<UUID, ReportedPosition> latest = new LinkedHashMap<>();
        jdbc.sql("""
                SELECT p.trip_id, p.occurred_at, p.latitude, p.longitude, p.speed_kph, p.heading_degrees, p.provider
                FROM unnest(ARRAY[:tripIds]::uuid[]) AS wanted(trip_id)
                CROSS JOIN LATERAL (
                    SELECT tp.trip_id, tp.occurred_at, tp.latitude, tp.longitude, tp.speed_kph,
                           tp.heading_degrees, tp.provider
                    FROM tms.tracking_position tp
                    WHERE tp.company_id = :companyId AND tp.trip_id = wanted.trip_id
                    ORDER BY tp.occurred_at DESC
                    LIMIT 1
                ) p
                """)
                .param("companyId", companyId)
                .param("tripIds", wanted)
                .query((rs, n) -> map(rs))
                .list()
                .forEach(position -> latest.put(position.tripId(), position));
        return latest;
    }

    @Override
    public List<ReportedPosition> recentTrack(UUID companyId, UUID tripId, int limit) {
        List<TrackingPosition> newestFirst = positions.findByCompanyIdAndTripIdOrderByOccurredAtDesc(companyId,
                tripId, Limit.of(Math.max(1, limit)));
        List<ReportedPosition> track = new ArrayList<>(newestFirst.size());
        for (int i = newestFirst.size() - 1; i >= 0; i--) {
            TrackingPosition position = newestFirst.get(i);
            track.add(new ReportedPosition(position.tripId(), position.occurredAt(), position.latitude(),
                    position.longitude(), position.speedKph(), position.headingDegrees(), position.provider()));
        }
        return track;
    }

    /**
     * One grouped statement: consecutive positions per trip by {@code LAG}, the haversine distance of
     * each leg in plain SQL (no PostGIS function, so nothing depends on where the extension lives), legs
     * under 15 m dropped as a parked phone's jitter.
     */
    @Override
    public Map<UUID, java.math.BigDecimal> drivenKmByTrip(UUID companyId, Collection<UUID> tripIds) {
        if (tripIds == null || tripIds.isEmpty()) {
            return Map.of();
        }
        List<UUID> wanted = new ArrayList<>(new LinkedHashSet<>(tripIds));
        if (wanted.size() > MAX_TRIPS) {
            wanted = wanted.subList(0, MAX_TRIPS);
        }
        Map<UUID, java.math.BigDecimal> driven = new LinkedHashMap<>();
        jdbc.sql("""
                WITH legs AS (
                    SELECT tp.trip_id,
                           radians(tp.latitude)  AS lat2, radians(tp.longitude) AS lon2,
                           radians(LAG(tp.latitude)  OVER w) AS lat1,
                           radians(LAG(tp.longitude) OVER w) AS lon1
                      FROM tms.tracking_position tp
                     WHERE tp.company_id = :companyId
                       AND tp.trip_id = ANY (ARRAY[:tripIds]::uuid[])
                    WINDOW w AS (PARTITION BY tp.trip_id ORDER BY tp.occurred_at)
                ), measured AS (
                    SELECT trip_id,
                           2 * 6371.0088 * asin(sqrt(
                               power(sin((lat2 - lat1) / 2), 2)
                               + cos(lat1) * cos(lat2) * power(sin((lon2 - lon1) / 2), 2))) AS km
                      FROM legs
                     WHERE lat1 IS NOT NULL
                )
                SELECT trip_id, round(CAST(SUM(km) FILTER (WHERE km >= 0.015) AS numeric), 2) AS km
                  FROM measured
                 GROUP BY trip_id
                """)
                .param("companyId", companyId)
                .param("tripIds", wanted)
                .query((rs, n) -> Map.entry(rs.getObject("trip_id", UUID.class),
                        rs.getBigDecimal("km") == null ? java.math.BigDecimal.ZERO : rs.getBigDecimal("km")))
                .list()
                .forEach(entry -> driven.put(entry.getKey(), entry.getValue()));
        return driven;
    }

    /**
     * One statement: the newest position per trip (the {@code LATERAL ... LIMIT 1} probe of
     * {@link #latestByTrip}), the positions of the look-back window behind it with their haversine distance
     * to it, and the earliest of those after the last one that was further than {@code radiusM}.
     */
    @Override
    public Map<UUID, OffsetDateTime> stationarySinceByTrip(UUID companyId, Collection<UUID> tripIds, int radiusM,
            int lookbackMinutes) {
        if (tripIds == null || tripIds.isEmpty()) {
            return Map.of();
        }
        List<UUID> wanted = new ArrayList<>(new LinkedHashSet<>(tripIds));
        if (wanted.size() > MAX_TRIPS) {
            wanted = wanted.subList(0, MAX_TRIPS);
        }
        Map<UUID, OffsetDateTime> since = new LinkedHashMap<>();
        jdbc.sql("""
                WITH latest AS (
                    SELECT p.trip_id, p.occurred_at, p.latitude, p.longitude
                    FROM unnest(ARRAY[:tripIds]::uuid[]) AS wanted(trip_id)
                    CROSS JOIN LATERAL (
                        SELECT tp.trip_id, tp.occurred_at, tp.latitude, tp.longitude
                        FROM tms.tracking_position tp
                        WHERE tp.company_id = :companyId AND tp.trip_id = wanted.trip_id
                        ORDER BY tp.occurred_at DESC
                        LIMIT 1
                    ) p
                ), recent AS (
                    SELECT tp.trip_id, tp.occurred_at,
                           2 * 6371008.8 * asin(sqrt(
                               power(sin(radians(tp.latitude - l.latitude) / 2), 2)
                               + cos(radians(l.latitude)) * cos(radians(tp.latitude))
                                 * power(sin(radians(tp.longitude - l.longitude) / 2), 2))) AS meters
                    FROM latest l
                    JOIN tms.tracking_position tp
                      ON tp.company_id = :companyId AND tp.trip_id = l.trip_id
                     AND tp.occurred_at >= l.occurred_at - make_interval(mins => :lookback)
                     AND tp.occurred_at <= l.occurred_at
                ), moved AS (
                    SELECT trip_id, max(occurred_at) FILTER (WHERE meters > :radius) AS last_away
                    FROM recent GROUP BY trip_id
                )
                SELECT r.trip_id, min(r.occurred_at) AS since
                FROM recent r JOIN moved m ON m.trip_id = r.trip_id
                WHERE m.last_away IS NULL OR r.occurred_at > m.last_away
                GROUP BY r.trip_id
                """)
                .param("companyId", companyId)
                .param("tripIds", wanted)
                .param("lookback", Math.max(1, lookbackMinutes))
                .param("radius", (double) Math.max(1, radiusM))
                .query((rs, n) -> Map.entry(rs.getObject("trip_id", UUID.class),
                        rs.getObject("since", OffsetDateTime.class)))
                .list()
                .forEach(entry -> since.put(entry.getKey(), entry.getValue()));
        return since;
    }

    private static ReportedPosition map(ResultSet rs) throws SQLException {
        return new ReportedPosition(rs.getObject("trip_id", UUID.class),
                rs.getObject("occurred_at", OffsetDateTime.class), rs.getBigDecimal("latitude"),
                rs.getBigDecimal("longitude"), rs.getBigDecimal("speed_kph"), rs.getBigDecimal("heading_degrees"),
                rs.getString("provider"));
    }
}
