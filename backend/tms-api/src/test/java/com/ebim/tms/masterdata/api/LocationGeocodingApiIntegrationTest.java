package com.ebim.tms.masterdata.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ebim.tms.database.DockerAvailability;
import com.ebim.tms.database.PostgresTestDatabase;
import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.geocoding.GeoPrecision;
import com.ebim.tms.shared.geocoding.GeocodeCandidate;
import com.ebim.tms.shared.geocoding.GeocodeQuery;
import com.ebim.tms.shared.geocoding.GeocodeResult;
import com.ebim.tms.shared.geocoding.GeocodingPort;
import com.ebim.tms.shared.security.TestJwts;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Geocoding of the Location master (migration V79) end to end: the real filter chain, a freshly
 * migrated PostgreSQL with V79's checks, and a stand-in {@link GeocodingPort} - no geocoder is
 * contacted. Proves the three endpoints, the provenance columns, tenancy and the audit trail.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(LocationGeocodingApiIntegrationTest.Overrides.class)
class LocationGeocodingApiIntegrationTest {

    private static final String BASE = "/api/v1/masterdata/locations";

    private static final UUID ORGANIZATION = UUID.fromString("79797979-0000-4000-8000-000000000001");
    private static final UUID COMPANY_A = UUID.fromString("79797979-0000-4000-8000-0000000000c1");
    private static final UUID COMPANY_B = UUID.fromString("79797979-0000-4000-8000-0000000000c2");
    private static final UUID ADMIN_AUTH = UUID.fromString("79797979-0000-4000-8000-0000000000e1");
    private static final UUID VIEWER_AUTH = UUID.fromString("79797979-0000-4000-8000-0000000000e2");

    private static String jdbcUrl;

    @Autowired
    private MockMvc mockMvc;

    private String adminToken;
    private String viewerToken;

    /** Answers from the address line alone, the way a geocoder would, without one. */
    static final class StubGeocoder implements GeocodingPort {

        @Override
        public String providerName() {
            return "STUB";
        }

        @Override
        public boolean isAvailable() {
            return true;
        }

        @Override
        public GeocodeResult geocode(GeocodeQuery query, int limit) {
            String address = query.address() == null ? "" : query.address();
            if (address.startsWith("Av. Unica")) {
                return GeocodeResult.found("STUB", List.of(candidate("-12.089700", "-76.971400",
                        GeoPrecision.ADDRESS, "0.80")));
            }
            if (address.startsWith("Calle Repetida")) {
                return GeocodeResult.found("STUB", List.of(
                        candidate("-12.089700", "-76.971400", GeoPrecision.STREET, "0.70"),
                        candidate("-2.170000", "-79.920000", GeoPrecision.STREET, "0.69")));
            }
            return GeocodeResult.notFound("STUB");
        }

        private static GeocodeCandidate candidate(String lat, String lon, GeoPrecision precision, String confidence) {
            return new GeocodeCandidate(new BigDecimal(lat), new BigDecimal(lon), "Stub " + lat, precision,
                    new BigDecimal(confidence), "STUB");
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Overrides {
        @Bean
        @Primary
        JwtDecoder testJwtDecoder() {
            return TestJwts.decoder();
        }

        @Bean
        @Primary
        GeocodingPort stubGeocodingPort() {
            return new StubGeocoder();
        }
    }

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_location_geocoding_api");
        seedFixture();
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestDatabase::username);
        registry.add("spring.datasource.password", PostgresTestDatabase::password);
    }

    private static void seedFixture() {
        execute("""
                INSERT INTO tms.organization (id, code, name) VALUES ('%s', 'GEO-ORG', 'Geocoding Organization');
                INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES
                    ('%s', '%s', 'GEO-A', 'Company A', 'America/Lima'),
                    ('%s', '%s', 'GEO-B', 'Company B', 'America/Lima');
                INSERT INTO tms.app_user (auth_user_id, email, full_name) VALUES
                    ('%s', 'geo.admin@example.invalid', 'Geo Admin'),
                    ('%s', 'geo.viewer@example.invalid', 'Geo Viewer');
                """.formatted(ORGANIZATION, COMPANY_A, ORGANIZATION, COMPANY_B, ORGANIZATION, ADMIN_AUTH, VIEWER_AUTH));
        membership("geo.admin@example.invalid", COMPANY_A, "COMPANY_ADMIN");
        membership("geo.admin@example.invalid", COMPANY_B, "COMPANY_ADMIN");
        membership("geo.viewer@example.invalid", COMPANY_A, "VIEWER");
    }

    private static void membership(String email, UUID companyId, String roleCode) {
        execute("""
                INSERT INTO tms.membership (app_user_id, organization_id, company_id)
                SELECT id, '%s', '%s' FROM tms.app_user WHERE email = '%s';
                INSERT INTO tms.membership_role (membership_id, role_id)
                SELECT m.id, r.id FROM tms.membership m
                JOIN tms.app_user u ON u.id = m.app_user_id AND u.email = '%s'
                JOIN tms.role r ON r.code = '%s'
                WHERE m.company_id = '%s';
                """.formatted(ORGANIZATION, companyId, email, email, roleCode, companyId));
    }

    private static void execute(String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl);
                var statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException failed) {
            throw new IllegalStateException("could not seed the geocoding fixture", failed);
        }
    }

    private static String singleValue(String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl);
                var statement = connection.createStatement();
                var resultSet = statement.executeQuery(sql)) {
            return resultSet.next() ? resultSet.getString(1) : null;
        } catch (SQLException failed) {
            throw new IllegalStateException("query failed: " + sql, failed);
        }
    }

    @BeforeEach
    void mintTokens() {
        adminToken = TestJwts.validFor(ADMIN_AUTH);
        viewerToken = TestJwts.validFor(VIEWER_AUTH);
    }

    private MockHttpServletRequestBuilder as(String token, MockHttpServletRequestBuilder builder, UUID companyId) {
        return builder.header("Authorization", "Bearer " + token)
                .header(ApiHeaders.COMPANY_ID, companyId.toString())
                .contentType(MediaType.APPLICATION_JSON);
    }

    private static String location(String code, String address, String latitude, String longitude) {
        return """
                {"code":"%s","name":"%s Name","type":"STORE","roles":["DESTINATION"],
                 "address":"%s","district":"Santiago de Surco","province":"Lima","department":"Lima",
                 "country":"PE","timeZone":"America/Lima","latitude":%s,"longitude":%s,"serviceTimeMinutes":10}
                """.formatted(code, code, address, latitude, longitude);
    }

    private String create(UUID companyId, String body) throws Exception {
        return mockMvc.perform(as(adminToken, post(BASE), companyId).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
    }

    @Test
    @DisplayName("preview returns candidates and writes nothing; it needs the manage permission")
    void preview() throws Exception {
        mockMvc.perform(as(adminToken, post(BASE + "/geocode-preview"), COMPANY_A)
                        .content("{\"address\":\"Calle Repetida 1\",\"district\":\"Surco\",\"country\":\"PE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.provider").value("STUB"))
                .andExpect(jsonPath("$.status").value("FOUND"))
                .andExpect(jsonPath("$.candidates.length()").value(2))
                .andExpect(jsonPath("$.candidates[0].precision").value("STREET"))
                .andExpect(jsonPath("$.query").value("Calle Repetida 1, Surco, Perú"));

        mockMvc.perform(as(viewerToken, post(BASE + "/geocode-preview"), COMPANY_A)
                        .content("{\"address\":\"Av. Unica 100\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("applying a chosen candidate stores the point as GEOCODED with its precision, audited")
    void applyChosen() throws Exception {
        String id = JsonPath.read(create(COMPANY_A, location("GEO-APPLY", "Av. Unica 100", "null", "null")), "$.id");

        mockMvc.perform(as(adminToken, post(BASE + "/" + id + "/geocode"), COMPANY_A)
                        .content("{\"latitude\":-12.0897,\"longitude\":-76.9714,\"precision\":\"ADDRESS\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.latitude").value(-12.0897))
                .andExpect(jsonPath("$.geoSource").value("GEOCODED"))
                .andExpect(jsonPath("$.geoPrecision").value("ADDRESS"))
                .andExpect(jsonPath("$.geocodedAt").isNotEmpty());

        assertThat(singleValue("SELECT geo_source || '/' || geo_precision FROM tms.location WHERE id = '" + id + "'"))
                .isEqualTo("GEOCODED/ADDRESS");
        assertThat(singleValue("SELECT count(*) FROM tms.audit_event WHERE aggregate_id = '" + id
                + "' AND action = 'UPDATE' AND metadata LIKE '%GEOCODED%'")).isEqualTo("1");
    }

    @Test
    @DisplayName("another company's location is not found, not geocoded")
    void tenancy() throws Exception {
        String id = JsonPath.read(create(COMPANY_B, location("AA-OTHER", "Av. Unica 1", "null", "null")), "$.id");

        mockMvc.perform(as(adminToken, post(BASE + "/" + id + "/geocode"), COMPANY_A)
                        .content("{\"latitude\":-12.0897,\"longitude\":-76.9714,\"precision\":\"ADDRESS\"}"))
                .andExpect(status().isNotFound());
        assertThat(singleValue("SELECT latitude FROM tms.location WHERE id = '" + id + "'")).isNull();
    }

    @Test
    @DisplayName("a typed point is MANUAL; one chosen in the form says GEOCODED; moving it again is MANUAL")
    void provenanceThroughTheForm() throws Exception {
        String body = create(COMPANY_A, location("GEO-FORM", "Av. Form 1", "-12.05", "-77.04"));
        String id = JsonPath.read(body, "$.id");
        assertThat((String) JsonPath.read(body, "$.geoSource")).isEqualTo("MANUAL");

        String geocoded = location("GEO-FORM", "Av. Form 1", "-12.0897", "-76.9714")
                .replace("\"serviceTimeMinutes\":10}", "\"serviceTimeMinutes\":10,\"geoSource\":\"GEOCODED\",\"geoPrecision\":\"STREET\"}");
        mockMvc.perform(as(adminToken, put(BASE + "/" + id), COMPANY_A).content(geocoded))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.geoSource").value("GEOCODED"))
                .andExpect(jsonPath("$.geoPrecision").value("STREET"));

        mockMvc.perform(as(adminToken, put(BASE + "/" + id), COMPANY_A)
                        .content(location("GEO-FORM", "Av. Form 1", "-12.10", "-76.98")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.geoSource").value("MANUAL"))
                .andExpect(jsonPath("$.geoPrecision").doesNotExist());
    }

    @Test
    @DisplayName("bulk geocoding applies the unambiguous, reports the rest, and leaves other companies alone")
    void bulk() throws Exception {
        // Company B has its own batch; codes are prefixed so the cursor walks them in this order.
        create(COMPANY_B, location("BULK-1", "Av. Unica 200", "null", "null"));
        create(COMPANY_B, location("BULK-2", "Calle Repetida 5", "null", "null"));
        create(COMPANY_B, location("BULK-3", "Pasaje Inexistente 9", "null", "null"));
        create(COMPANY_A, location("BULK-A", "Av. Unica 300", "null", "null"));

        String report = mockMvc.perform(as(adminToken, post(BASE + "/geocode-missing"), COMPANY_B)
                        .content("{\"afterCode\":\"BULK\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.geocoded").value(1))
                .andExpect(jsonPath("$.ambiguous").value(1))
                .andExpect(jsonPath("$.failed").value(1))
                .andExpect(jsonPath("$.items[0].code").value("BULK-1"))
                .andExpect(jsonPath("$.items[0].outcome").value("GEOCODED"))
                .andExpect(jsonPath("$.items[1].reason").value("MULTIPLE_MATCHES"))
                .andExpect(jsonPath("$.items[2].reason").value("NOT_FOUND"))
                .andReturn().getResponse().getContentAsString();
        assertThat((Integer) JsonPath.read(report, "$.remaining")).isZero();

        assertThat(singleValue("SELECT geo_source FROM tms.location WHERE company_id = '" + COMPANY_B
                + "' AND code = 'BULK-1'")).isEqualTo("GEOCODED");
        assertThat(singleValue("SELECT latitude FROM tms.location WHERE company_id = '" + COMPANY_B
                + "' AND code = 'BULK-2'")).isNull();
        // Company A's location without coordinates was not touched by company B's batch.
        assertThat(singleValue("SELECT latitude FROM tms.location WHERE company_id = '" + COMPANY_A
                + "' AND code = 'BULK-A'")).isNull();

        // A body is optional.
        mockMvc.perform(as(adminToken, post(BASE + "/geocode-missing"), COMPANY_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.examined").isNumber());

        mockMvc.perform(as(viewerToken, post(BASE + "/geocode-missing"), COMPANY_A))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("V79 refuses provenance without a point, and precision on a manual point")
    void databaseChecks() {
        String id = singleValue("INSERT INTO tms.location (company_id, code, name, location_type, country, time_zone)"
                + " VALUES ('" + COMPANY_A + "', 'GEO-CHECK', 'Check', 'STORE', 'PE', 'America/Lima') RETURNING id");

        assertRefused("UPDATE tms.location SET geo_source = 'GEOCODED' WHERE id = '" + id + "'");
        assertRefused("UPDATE tms.location SET latitude = -12, longitude = -77, geo_source = 'MANUAL',"
                + " geo_precision = 'ADDRESS' WHERE id = '" + id + "'");
        assertRefused("UPDATE tms.location SET latitude = -12, longitude = -77, geo_source = 'MANUAL',"
                + " geocoded_at = now() WHERE id = '" + id + "'");
        assertRefused("UPDATE tms.location SET latitude = -12, longitude = -77, geo_source = 'GUESSED'"
                + " WHERE id = '" + id + "'");
    }

    private static void assertRefused(String sql) {
        try (var connection = PostgresTestDatabase.connect(jdbcUrl);
                var statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException refused) {
            assertThat(refused.getSQLState()).isEqualTo("23514");
            return;
        }
        throw new AssertionError("expected a check violation for: " + sql);
    }
}
