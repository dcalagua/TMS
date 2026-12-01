package com.ebim.tms.routing.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.database.DockerAvailability;
import com.ebim.tms.database.PostgresTestDatabase;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.RoutingPort;
import com.ebim.tms.shared.reference.RoutingSource;
import com.ebim.tms.shared.reference.TravelEstimate;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

/**
 * The bulk cache path against real PostgreSQL (ADR-034 scale addendum): the batched upsert lands
 * on the generated grid and {@code uq_travel_estimate_leg}, a second upsert of the same legs
 * refreshes rather than collides, and the block read finds them again - scoped to the company.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest
@ActiveProfiles("test")
class TravelEstimateBulkStoreIntegrationTest {

    private static final GeoPoint LIMA = point("-12.046374", "-77.042793");
    private static final GeoPoint CALLAO = point("-12.052780", "-77.132790");
    private static final GeoPoint LURIN = point("-12.274000", "-76.876000");

    private static String jdbcUrl;
    private static UUID companyA;
    private static UUID companyB;

    @Autowired
    private TravelEstimateBulkStore store;

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_routing_bulk");
        execute("INSERT INTO tms.organization (code, name) VALUES ('RB-ORG', 'Routing Bulk Org')");
        execute("""
                INSERT INTO tms.company (organization_id, code, name, time_zone)
                SELECT o.id, v.code, v.name, 'America/Lima'
                FROM tms.organization o
                JOIN (VALUES ('RB-A', 'Bulk A'), ('RB-B', 'Bulk B')) AS v(code, name) ON true
                WHERE o.code = 'RB-ORG'
                """);
        companyA = companyId("RB-A");
        companyB = companyId("RB-B");
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
    }

    private static GeoPoint point(String latitude, String longitude) {
        return new GeoPoint(new BigDecimal(latitude), new BigDecimal(longitude));
    }

    private static TravelEstimate road(String km, int minutes, OffsetDateTime at) {
        return TravelEstimate.computed(new BigDecimal(km), Duration.ofMinutes(minutes), "OSRM_DRIVING",
                RoutingSource.PROVIDER, at);
    }

    @Test
    @Transactional
    @DisplayName("an upserted block is read back fresh, a second upsert refreshes in place, and the company scopes it")
    void upsertThenFind() {
        OffsetDateTime now = OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS);
        Map<RoutingPort.Leg, TravelEstimate> legs = new LinkedHashMap<>();
        legs.put(new RoutingPort.Leg(LIMA, CALLAO), road("11.200", 24, now));
        legs.put(new RoutingPort.Leg(CALLAO, LIMA), road("11.900", 26, now));
        legs.put(new RoutingPort.Leg(LIMA, LURIN), road("33.500", 48, now));

        store.upsert(companyA, legs, now.plusDays(30));
        // The same legs again with new figures: ON CONFLICT refreshes, no unique violation.
        legs.put(new RoutingPort.Leg(LIMA, CALLAO), road("11.300", 25, now));
        store.upsert(companyA, legs, now.plusDays(30));

        // A coordinate differing in the sixth decimal is the same grid point.
        RoutingPort.Leg nearby = new RoutingPort.Leg(point("-12.046399", "-77.042751"), CALLAO);
        Map<RoutingPort.Leg, TravelEstimate> found = store.findFresh(companyA, "OSRM_DRIVING",
                List.of(nearby, new RoutingPort.Leg(CALLAO, LIMA), new RoutingPort.Leg(LURIN, LIMA)), now);

        assertThat(found).containsOnlyKeys(nearby, new RoutingPort.Leg(CALLAO, LIMA));
        assertThat(found.get(nearby).distanceKm()).isEqualByComparingTo("11.300");
        assertThat(found.get(nearby).servedFromCache()).isTrue();
        assertThat(found.get(nearby).source()).isEqualTo(RoutingSource.PROVIDER);
        assertThat(store.findFresh(companyB, "OSRM_DRIVING", List.of(new RoutingPort.Leg(LIMA, CALLAO)), now))
                .isEmpty();
        assertThat(store.findFresh(companyA, "OSRM_DRIVING", List.of(new RoutingPort.Leg(LIMA, CALLAO)),
                now.plusDays(31))).as("an expired row is not fresh").isEmpty();
    }

    private static UUID companyId(String code) {
        try (Connection connection = PostgresTestDatabase.connect(jdbcUrl);
                Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery("SELECT id FROM tms.company WHERE code = '" + code + "'")) {
            resultSet.next();
            return UUID.fromString(resultSet.getString(1));
        } catch (SQLException failed) {
            throw new IllegalStateException("could not read the fixture", failed);
        }
    }

    private static void execute(String sql) {
        try (Connection connection = PostgresTestDatabase.connect(jdbcUrl);
                Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException failed) {
            throw new IllegalStateException("could not seed the fixture", failed);
        }
    }
}
