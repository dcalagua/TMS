package com.ebim.tms.routing.infrastructure;

import com.ebim.tms.routing.application.port.TravelEstimateBulkCachePort;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.RoutingPort;
import com.ebim.tms.shared.reference.RoutingSource;
import com.ebim.tms.shared.reference.TravelEstimate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Array;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The routing cache read and written in bulk, for matrices too large to walk leg by leg (ADR-034
 * scale addendum).
 *
 * <p><b>Why plain JDBC beside {@link TravelEstimateRepository}.</b> A 500-place matrix is a
 * quarter of a million legs. Through JPA that was a {@code SELECT} and a {@code saveAndFlush} per
 * leg - half a million round trips - and every row read stayed managed in the persistence context
 * until the transaction ended. Here a whole block of origins is one statement, nothing read is
 * managed, and the write is one batched upsert. Small matrices keep the JPA path in
 * {@code RoutingService}, whose behaviour (and tests) this does not touch.
 *
 * <p><b>Same table, same grid, same rules.</b> Lookups compare on the generated 4-decimal key
 * columns with the same {@code round(x, 4)} the generation uses; the upsert is
 * {@code ON CONFLICT} on {@code uq_travel_estimate_leg}'s columns, so two instances caching the
 * same leg cost one row and never abort the caller's transaction (which a unique violation in
 * PostgreSQL would). Every statement names the company; RLS (ADR-005) is the second line.
 */
@Component
public class TravelEstimateBulkStore implements TravelEstimateBulkCachePort {

    /** Origins per lookup statement: bounds the array parameters and the rows one statement returns. */
    static final int ORIGINS_PER_QUERY = 100;

    /** Rows per JDBC batch. */
    static final int ROWS_PER_BATCH = 1000;

    private static final String FIND_SQL = """
            SELECT origin_key_lat, origin_key_lon, destination_key_lat, destination_key_lon,
                   distance_km, travel_minutes, provider, source, calculated_at
              FROM tms.travel_estimate
             WHERE company_id = ?
               AND provider = ?
               AND expires_at > ?
               AND (origin_key_lat, origin_key_lon) IN (
                   SELECT round(o.lat, 4), round(o.lon, 4)
                     FROM unnest(CAST(? AS numeric[]), CAST(? AS numeric[])) AS o(lat, lon))
               AND (destination_key_lat, destination_key_lon) IN (
                   SELECT round(d.lat, 4), round(d.lon, 4)
                     FROM unnest(CAST(? AS numeric[]), CAST(? AS numeric[])) AS d(lat, lon))
            """;

    private static final String UPSERT_SQL = """
            INSERT INTO tms.travel_estimate (company_id, origin_latitude, origin_longitude,
                                             destination_latitude, destination_longitude, distance_km,
                                             travel_minutes, provider, source, calculated_at, expires_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (company_id, origin_key_lat, origin_key_lon, destination_key_lat, destination_key_lon,
                         provider)
            DO UPDATE SET distance_km = EXCLUDED.distance_km,
                          travel_minutes = EXCLUDED.travel_minutes,
                          source = EXCLUDED.source,
                          calculated_at = EXCLUDED.calculated_at,
                          expires_at = EXCLUDED.expires_at,
                          updated_at = now()
            """;

    private final JdbcTemplate jdbc;

    public TravelEstimateBulkStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * The fresh cached answers for {@code legs} under {@code provider}, keyed by the asked leg.
     * Legs with no fresh row are simply absent. Every answer is marked as served from the cache.
     */
    @Override
    public Map<RoutingPort.Leg, TravelEstimate> findFresh(UUID companyId, String provider,
            Collection<RoutingPort.Leg> legs, OffsetDateTime now) {
        Map<GridLeg, List<RoutingPort.Leg>> wanted = new HashMap<>();
        Set<GridPoint> origins = new LinkedHashSet<>();
        Set<GridPoint> destinations = new LinkedHashSet<>();
        for (RoutingPort.Leg leg : legs) {
            GridPoint origin = GridPoint.of(leg.origin());
            GridPoint destination = GridPoint.of(leg.destination());
            wanted.computeIfAbsent(new GridLeg(origin, destination), ignored -> new ArrayList<>(1)).add(leg);
            origins.add(origin);
            destinations.add(destination);
        }
        Map<RoutingPort.Leg, TravelEstimate> found = new HashMap<>();
        if (wanted.isEmpty()) {
            return found;
        }
        BigDecimal[] destinationLats = destinations.stream().map(GridPoint::lat).toArray(BigDecimal[]::new);
        BigDecimal[] destinationLons = destinations.stream().map(GridPoint::lon).toArray(BigDecimal[]::new);
        List<GridPoint> originList = List.copyOf(origins);
        for (int from = 0; from < originList.size(); from += ORIGINS_PER_QUERY) {
            List<GridPoint> block = originList.subList(from, Math.min(from + ORIGINS_PER_QUERY, originList.size()));
            BigDecimal[] originLats = block.stream().map(GridPoint::lat).toArray(BigDecimal[]::new);
            BigDecimal[] originLons = block.stream().map(GridPoint::lon).toArray(BigDecimal[]::new);
            jdbc.query(connection -> {
                PreparedStatement statement = connection.prepareStatement(FIND_SQL);
                statement.setObject(1, companyId);
                statement.setString(2, provider);
                statement.setObject(3, now);
                statement.setArray(4, numericArray(connection, originLats));
                statement.setArray(5, numericArray(connection, originLons));
                statement.setArray(6, numericArray(connection, destinationLats));
                statement.setArray(7, numericArray(connection, destinationLons));
                return statement;
            }, row -> {
                GridLeg key = new GridLeg(
                        new GridPoint(grid(row.getBigDecimal(1)), grid(row.getBigDecimal(2))),
                        new GridPoint(grid(row.getBigDecimal(3)), grid(row.getBigDecimal(4))));
                List<RoutingPort.Leg> asked = wanted.get(key);
                if (asked == null) {
                    return;
                }
                TravelEstimate estimate = new TravelEstimate(row.getBigDecimal(5),
                        Duration.ofMinutes(row.getInt(6)), row.getString(7),
                        RoutingSource.valueOf(row.getString(8)), true,
                        row.getObject(9, OffsetDateTime.class));
                asked.forEach(leg -> found.put(leg, estimate));
            });
        }
        return found;
    }

    /** Stores (or refreshes) every answer in batches; a leg another instance stored first is refreshed. */
    @Override
    public void upsert(UUID companyId, Map<RoutingPort.Leg, TravelEstimate> answers, OffsetDateTime expiresAt) {
        List<Object[]> rows = new ArrayList<>(Math.min(answers.size(), ROWS_PER_BATCH));
        for (Map.Entry<RoutingPort.Leg, TravelEstimate> entry : answers.entrySet()) {
            GeoPoint origin = entry.getKey().origin();
            GeoPoint destination = entry.getKey().destination();
            TravelEstimate estimate = entry.getValue();
            rows.add(new Object[] {companyId, origin.latitude(), origin.longitude(), destination.latitude(),
                destination.longitude(), estimate.distanceKm(), (int) estimate.travelMinutes(), estimate.provider(),
                estimate.source().name(), estimate.calculatedAt(), expiresAt});
            if (rows.size() == ROWS_PER_BATCH) {
                jdbc.batchUpdate(UPSERT_SQL, rows);
                rows.clear();
            }
        }
        if (!rows.isEmpty()) {
            jdbc.batchUpdate(UPSERT_SQL, rows);
        }
    }

    private static Array numericArray(Connection connection, BigDecimal[] values) throws SQLException {
        return connection.createArrayOf("numeric", values);
    }

    /** The database's grid: {@code round(x, 4)}, half away from zero, as {@code HALF_UP} is. */
    static BigDecimal grid(BigDecimal value) {
        return value.setScale(4, RoundingMode.HALF_UP);
    }

    record GridPoint(BigDecimal lat, BigDecimal lon) {

        static GridPoint of(GeoPoint point) {
            return new GridPoint(grid(point.latitude()), grid(point.longitude()));
        }
    }

    record GridLeg(GridPoint origin, GridPoint destination) {
    }
}
