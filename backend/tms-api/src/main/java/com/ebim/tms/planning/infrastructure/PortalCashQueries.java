package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.application.port.PortalCashQueriesPort;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The trips of «Mi caja» (V98, ADR-046): one carrier's - for a driver, one driver's - trips of one operating
 * day that the portal shows (committed, not cancelled), and those that departed that day. The carrier and the
 * driver come from the resolved scope; the V57/V96 policies narrow the statement again in the database.
 */
@Repository
public class PortalCashQueries implements PortalCashQueriesPort {

    static final int MAX_TRIPS = 60;

    private final JdbcClient jdbc;

    public PortalCashQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<UUID> tripsOfDay(UUID companyId, UUID carrierId, UUID driverId, LocalDate day, String timeZone) {
        return jdbc.sql("""
                SELECT t.id
                  FROM tms.trip t
                 WHERE t.company_id = :companyId AND t.carrier_id = :carrierId
                   AND (CAST(:driverId AS uuid) IS NULL OR t.driver_id = CAST(:driverId AS uuid))
                   AND t.status IN ('CONFIRMED', 'READY_FOR_DISPATCH', 'IN_TRANSIT', 'COMPLETED')
                   AND (t.planning_date = :day
                        OR (t.actual_departure_at IS NOT NULL
                            AND CAST(t.actual_departure_at AT TIME ZONE :zone AS date) = :day))
                 ORDER BY t.planning_date, t.shipment_number
                 LIMIT :limit
                """)
                .param("companyId", companyId)
                .param("carrierId", carrierId)
                .param("driverId", driverId)
                .param("day", day)
                .param("zone", timeZone)
                .param("limit", MAX_TRIPS)
                .query(UUID.class)
                .list();
    }
}
