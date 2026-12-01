package com.ebim.tms.performance;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.shared.api.ApiHeaders;
import com.ebim.tms.shared.security.TestJwts;
import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Workstream E2: the hot read paths at the CLAUDE.md scale target, measured over real HTTP against a
 * real Tomcat, the production security chain and the ADR-005 tenant binding.
 *
 * <p><b>Off by default.</b> Run it with
 * {@code ./mvnw test -Dtest=ScaleEndpointsPerformanceTest -Dtms.perf=true [-Dtms.perf.label=after]}.
 * It needs Docker. With {@code -Dtms.perf.jdbc-url=jdbc:postgresql://127.0.0.1:PORT/DB} (loopback only)
 * it reuses a database that already holds the dataset - loading it once and measuring many times is
 * how the before/after comparison in {@code docs/performance/SCALE_10K_2026-12.md} was taken. Without
 * it, it starts its own bounded PostGIS container (2 GB, 4 CPUs), migrates it with Flyway and loads
 * {@link ScaleDataset}, then stops it.
 *
 * <p>Two phases: single user (each endpoint warmed, then measured sequentially, with the statement
 * count per request from {@link StatementCountingDataSource}), then {@value #DEFAULT_USERS} concurrent
 * users cycling through the screens a dispatch office keeps open. The report (p50/p95, statements,
 * payload, and the database's own top statements from {@code pg_stat_statements} when available) is
 * written to {@code target/perf/scale-<label>.md}.
 *
 * <p>Like {@link ControlTowerScalePerformanceTest}, nothing here asserts a duration: a laptop's
 * milliseconds are recorded, not enforced. It asserts that every request answered 2xx.
 */
@Tag("perf")
@EnabledIfSystemProperty(named = "tms.perf", matches = "true")
// DEBUG logging in the test profile would measure the logger, so it is lowered before the context
// starts (a @DynamicPropertySource value arrives after the logging system is initialised).
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"logging.level.com.ebim.tms=WARN", "logging.level.root=WARN",
                // The production read-cache TTLs (application.yml); the test profile turns them off.
                "tms.performance.read-cache.kpi-ttl=60s", "tms.performance.read-cache.control-tower-ttl=15s",
                "tms.performance.read-cache.delay-risk-ttl=15s"})
@ActiveProfiles("test")
@Import(ScaleEndpointsPerformanceTest.Overrides.class)
class ScaleEndpointsPerformanceTest {

    private static final int DEFAULT_USERS = 20;
    private static final String IMAGE = "postgis/postgis:17-3.5";
    private static final String DB_USER = System.getProperty("tms.perf.user", "tms_test");
    private static final String DB_PASSWORD = System.getProperty("tms.perf.password", "tms_test_local_only");

    private static String jdbcUrl;
    private static PostgreSQLContainer<?> container;
    private static Map<String, Long> loadTimings = Map.of();

    @LocalServerPort
    private int port;

    @TestConfiguration(proxyBeanMethods = false)
    static class Overrides {
        @Bean
        @Primary
        JwtDecoder testJwtDecoder() {
            return TestJwts.decoder();
        }

        @Bean
        static StatementCountingDataSource.Installer statementCountingInstaller() {
            return new StatementCountingDataSource.Installer();
        }
    }

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) throws Exception {
        String external = System.getProperty("tms.perf.jdbc-url");
        if (external != null && !external.isBlank()) {
            requireLoopback(external);
            jdbcUrl = external;
        } else {
            container = new PostgreSQLContainer<>(DockerImageName.parse(IMAGE).asCompatibleSubstituteFor("postgres"))
                    .withDatabaseName("tms_scale")
                    .withUsername(DB_USER)
                    .withPassword(DB_PASSWORD)
                    .withCreateContainerCmdModifier(cmd -> cmd.getHostConfig()
                            .withMemory(2L * 1024 * 1024 * 1024)
                            .withNanoCPUs(4_000_000_000L))
                    .withCommand("postgres", "-c", "shared_buffers=256MB", "-c", "work_mem=16MB",
                            "-c", "maintenance_work_mem=256MB", "-c", "max_wal_size=4GB",
                            "-c", "synchronous_commit=off", "-c", "max_connections=60",
                            "-c", "shared_preload_libraries=pg_stat_statements,auto_explain");
            container.start();
            jdbcUrl = container.getJdbcUrl();
        }
        try (Connection connection = DriverManager.getConnection(jdbcUrl, DB_USER, DB_PASSWORD)) {
            if (!hasSchema(connection)) {
                Flyway.configure().dataSource(jdbcUrl, DB_USER, DB_PASSWORD).locations("classpath:db/migration")
                        .schemas("tms").defaultSchema("tms").createSchemas(true).cleanDisabled(true).load().migrate();
            }
            if (!ScaleDataset.isLoaded(connection)) {
                loadTimings = ScaleDataset.load(connection);
            }
        }
        registry.add("spring.datasource.url", () -> jdbcUrl);
        registry.add("spring.datasource.username", () -> DB_USER);
        registry.add("spring.datasource.password", () -> DB_PASSWORD);
        // The production pool (application-prod.yml), not the test suite's two connections.
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "20");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "5");
    }

    private static boolean hasSchema(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery("SELECT to_regclass('tms.transport_order') IS NOT NULL")) {
            rows.next();
            return rows.getBoolean(1);
        }
    }

    private static void requireLoopback(String url) throws IOException {
        String rest = url.substring("jdbc:postgresql://".length());
        String host = rest.substring(0, rest.indexOf(':') > 0 ? rest.indexOf(':') : rest.indexOf('/'));
        if (!InetAddress.getByName(host).isLoopbackAddress()) {
            throw new IllegalStateException("tms.perf.jdbc-url must point at a loopback database, never a shared one");
        }
    }

    // ------------------------------------------------------------------ scenarios

    /** {@code optional}: an endpoint this build may not have (404 is recorded as "absent", not a failure). */
    private record Scenario(String name, String path, boolean inMix, boolean optional) {
        Scenario(String name, String path, boolean inMix) {
            this(name, path, inMix, false);
        }
    }

    private List<Scenario> scenarios() throws SQLException {
        LocalDate today = LocalDate.now(ScaleDataset.LIMA);
        String trip = scalar("SELECT id FROM tms.trip WHERE company_id = '" + ScaleDataset.COMPANY_A
                + "' AND planning_date = '" + today + "' AND status = 'IN_TRANSIT' ORDER BY trip_number LIMIT 1");
        String run = scalar("SELECT planning_run_id FROM tms.trip WHERE id = '" + trip + "'");
        // The second warehouse: the dataset's first one carries only the pool's NOT_READY fifth.
        String origin = scalar("SELECT id FROM tms.location WHERE company_id = '" + ScaleDataset.COMPANY_A
                + "' AND location_type = 'WAREHOUSE' ORDER BY code LIMIT 1 OFFSET 1");
        String carrier = scalar("SELECT id FROM tms.carrier WHERE company_id = '" + ScaleDataset.COMPANY_A
                + "' ORDER BY code LIMIT 1");
        LocalDate tomorrow = today.plusDays(1);
        String week = "planningDateFrom=" + today.minusDays(6) + "&planningDateTo=" + today;
        return List.of(
                new Scenario("control tower (nav counters, home)", "/monitoring/control-tower", true),
                new Scenario("control tower trips page", "/monitoring/control-tower/trips?size=50", false),
                new Scenario("copilot briefing", "/intelligence/control-tower/briefing", false),
                new Scenario("live fleet", "/monitoring/live-fleet", true),
                new Scenario("live fleet trip", "/monitoring/live-fleet/" + trip, false),
                new Scenario("delay-risk trips (full)", "/intelligence/delay-risk/trips", false),
                new Scenario("delay-risk, live map (stops=false)", "/intelligence/delay-risk/trips?stops=false", true),
                new Scenario("delay-risk, workspace (tripId)", "/intelligence/delay-risk/trips?tripId=" + trip, false),
                new Scenario("AI hub", "/intelligence/hub", false),
                new Scenario("AI hub insights", "/intelligence/hub/insights", false),
                new Scenario("AI value (90 d)", "/intelligence/value", false),
                new Scenario("orders, default page", "/orders?size=50", true),
                new Scenario("orders, NOT_READY", "/orders?size=50&status=NOT_READY", false),
                new Scenario("orders, today", "/orders?size=50&serviceDateFrom=" + today + "&serviceDateTo=" + today, true),
                new Scenario("orders count PLANNED (home)", "/orders?size=1&status=PLANNED", false),
                new Scenario("orders count DELIVERED (1 of 8 tab counters)", "/orders?size=1&status=DELIVERED", false),
                new Scenario("orders status counts (all 8 tabs)", "/orders/status-counts", false, true),
                new Scenario("orders, number search", "/orders?size=50&orderNumber=000123", false),
                new Scenario("eligible orders (pool)", "/planning/eligible-orders?size=50&originId=" + origin
                        + "&serviceDate=" + tomorrow, true),
                new Scenario("planning runs", "/planning/runs?size=20", false),
                new Scenario("planning board (run)", "/planning/runs/" + run, true),
                new Scenario("trips, today", "/planning/trips?size=50&planningDateFrom=" + today
                        + "&planningDateTo=" + today, true),
                new Scenario("trips, 7 days by carrier", "/planning/trips?size=50&carrierId=" + carrier + "&" + week, false),
                new Scenario("trip workspace", "/planning/trips/" + trip, true),
                new Scenario("trip events", "/planning/trips/" + trip + "/events", false),
                new Scenario("trip track", "/tracking/trips/" + trip, false),
                new Scenario("carrier invoices", "/settlement/invoices?size=50", false),
                new Scenario("carrier invoices by carrier", "/settlement/invoices?size=50&carrierId=" + carrier, false),
                new Scenario("KPIs (30 d)", "/reporting/kpis", false),
                new Scenario("notifications bell", "/notifications", true),
                new Scenario("shipment tracking", "/monitoring/shipment-tracking?size=50", true),
                new Scenario("shipment tracking summary", "/monitoring/shipment-tracking/summary", false),
                new Scenario("unread trip messages", "/planning/trip-messages/unread", true));
    }

    // ------------------------------------------------------------------ the run

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final String token = TestJwts.validFor(ScaleDataset.AUTH_USER);
    private final Queue<String> failures = new ConcurrentLinkedQueue<>();

    @Test
    @DisplayName("the hot read paths at 10,000 orders/day: single user and 20 concurrent users")
    void measure() throws Exception {
        int iterations = Integer.getInteger("tms.perf.iterations", 15);
        int users = Integer.getInteger("tms.perf.users", DEFAULT_USERS);
        int seconds = Integer.getInteger("tms.perf.seconds", 45);
        String label = System.getProperty("tms.perf.label", "run");
        String only = System.getProperty("tms.perf.only");
        List<Scenario> scenarios = scenarios().stream()
                .filter(s -> only == null || s.name().contains(only)).toList();

        StringBuilder report = new StringBuilder();
        report.append("# Scale run `").append(label).append("` - ").append(LocalDateTime.now()).append("\n\n");
        report.append(datasetSummary()).append('\n');
        if (!loadTimings.isEmpty()) {
            report.append("Load seconds: ").append(loadTimings).append("\n\n");
        }

        boolean statements = enableStatementStatistics();
        report.append("## Single user (").append(iterations).append(" measured requests after 2 warm-up)\n\n");
        report.append("| Endpoint | first ms | p50 ms | p95 ms | max ms | statements/request | KiB |\n"
                + "|---|---:|---:|---:|---:|---:|---:|\n");
        for (Scenario scenario : scenarios) {
            Result first = get(scenario);
            if (first.status() == 404 && scenario.optional()) {
                report.append("| ").append(scenario.name()).append(" | absent in this build | | | | | |\n");
                continue;
            }
            get(scenario);
            List<Long> latencies = new ArrayList<>();
            long statementsBefore = StatementCountingDataSource.application();
            long bytes = 0;
            for (int i = 0; i < iterations; i++) {
                Result result = get(scenario);
                latencies.add(result.nanos());
                bytes = result.bytes();
            }
            double perRequest = (StatementCountingDataSource.application() - statementsBefore) / (double) iterations;
            Collections.sort(latencies);
            report.append(String.format("| %s | %.1f | %.1f | %.1f | %.1f | %.1f | %.1f |%n", scenario.name(),
                    ms(first.nanos()), ms(percentile(latencies, 50)), ms(percentile(latencies, 95)), ms(latencies.getLast()),
                    perRequest, bytes / 1024.0));
        }
        if (statements) {
            report.append("\n### Database: top statements by total time (single-user phase)\n\n")
                    .append(topStatements()).append('\n');
        }

        List<Scenario> mix = scenarios.stream().filter(Scenario::inMix).toList();
        if (users > 0 && !mix.isEmpty()) {
            report.append(concurrent(mix, users, seconds));
        }

        Path out = Path.of("target", "perf", "scale-" + label + ".md");
        Files.createDirectories(out.getParent());
        Files.writeString(out, report.toString(), StandardCharsets.UTF_8);
        System.out.println(report);
        System.out.println("[perf] report written to " + out.toAbsolutePath());
        if (container != null) {
            container.stop();
        }
        assertThat(failures).as("every request answers 2xx").isEmpty();
    }

    private String concurrent(List<Scenario> mix, int users, int seconds) throws InterruptedException {
        Map<String, Queue<Long>> latencies = new ConcurrentHashMap<>();
        AtomicInteger requests = new AtomicInteger();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        CountDownLatch done = new CountDownLatch(users);
        ExecutorService pool = Executors.newFixedThreadPool(users);
        long started = System.nanoTime();
        for (int u = 0; u < users; u++) {
            int offset = u;
            pool.submit(() -> {
                try {
                    int i = offset;
                    while (System.nanoTime() < deadline) {
                        Scenario scenario = mix.get(i++ % mix.size());
                        Result result = get(scenario);
                        latencies.computeIfAbsent(scenario.name(), k -> new ConcurrentLinkedQueue<>()).add(result.nanos());
                        requests.incrementAndGet();
                    }
                } finally {
                    done.countDown();
                }
            });
        }
        done.await(seconds + 300L, TimeUnit.SECONDS);
        pool.shutdownNow();
        double elapsed = (System.nanoTime() - started) / 1e9;
        StringBuilder out = new StringBuilder();
        out.append(String.format("%n## %d concurrent users, %d s, %d requests (%.1f req/s), %d failures%n%n",
                users, seconds, requests.get(), requests.get() / elapsed, failures.size()));
        out.append("| Endpoint | requests | p50 ms | p95 ms | max ms |\n|---|---:|---:|---:|---:|\n");
        for (Scenario scenario : mix) {
            List<Long> sorted = new ArrayList<>(latencies.getOrDefault(scenario.name(), new ConcurrentLinkedQueue<>()));
            if (sorted.isEmpty()) {
                continue;
            }
            Collections.sort(sorted);
            out.append(String.format("| %s | %d | %.1f | %.1f | %.1f |%n", scenario.name(), sorted.size(),
                    ms(percentile(sorted, 50)), ms(percentile(sorted, 95)), ms(sorted.getLast())));
        }
        return out.toString();
    }

    private record Result(long nanos, long bytes, int status) {}

    private Result get(Scenario scenario) {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1" + scenario.path()))
                .header("Authorization", "Bearer " + token)
                .header(ApiHeaders.COMPANY_ID, ScaleDataset.COMPANY_A.toString())
                .timeout(Duration.ofSeconds(120))
                .GET().build();
        long started = System.nanoTime();
        try {
            HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
            long nanos = System.nanoTime() - started;
            if (response.statusCode() / 100 != 2 && !(scenario.optional() && response.statusCode() == 404)) {
                failures.add(scenario.name() + " -> " + response.statusCode() + " "
                        + new String(response.body(), StandardCharsets.UTF_8).lines().findFirst().orElse(""));
            }
            return new Result(nanos, response.body().length, response.statusCode());
        } catch (IOException | InterruptedException failed) {
            failures.add(scenario.name() + " -> " + failed);
            return new Result(System.nanoTime() - started, 0, 0);
        }
    }

    // ------------------------------------------------------------------ database side

    private boolean enableStatementStatistics() {
        try (Connection connection = DriverManager.getConnection(jdbcUrl, DB_USER, DB_PASSWORD);
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE EXTENSION IF NOT EXISTS pg_stat_statements");
            statement.execute("SELECT pg_stat_statements_reset()");
            return true;
        } catch (SQLException unavailable) {
            System.out.println("[perf] pg_stat_statements unavailable: " + unavailable.getMessage());
            return false;
        }
    }

    private String topStatements() {
        StringBuilder out = new StringBuilder("| calls | mean ms | total ms | rows/call | statement |\n|---:|---:|---:|---:|---|\n");
        try (Connection connection = DriverManager.getConnection(jdbcUrl, DB_USER, DB_PASSWORD);
                Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery("SELECT calls, mean_exec_time, total_exec_time,"
                        + " rows::float8 / greatest(calls, 1), regexp_replace(query, '\\s+', ' ', 'g')"
                        + " FROM pg_stat_statements WHERE query NOT ILIKE '%pg_stat_statements%'"
                        + " AND query NOT ILIKE '%set_config%' ORDER BY total_exec_time DESC LIMIT 25")) {
            while (rows.next()) {
                String query = rows.getString(5);
                out.append(String.format("| %d | %.2f | %.0f | %.1f | `%s` |%n", rows.getLong(1), rows.getDouble(2),
                        rows.getDouble(3), rows.getDouble(4),
                        query.substring(0, Math.min(220, query.length())).replace("|", "\\|")));
            }
        } catch (SQLException failed) {
            out.append("(could not read pg_stat_statements: ").append(failed.getMessage()).append(")\n");
        }
        return out.toString();
    }

    private String datasetSummary() throws SQLException {
        StringBuilder out = new StringBuilder("| Table | rows | size |\n|---|---:|---:|\n");
        try (Connection connection = DriverManager.getConnection(jdbcUrl, DB_USER, DB_PASSWORD);
                Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery("SELECT c.relname, c.reltuples::bigint,"
                        + " pg_size_pretty(pg_total_relation_size(c.oid)) FROM pg_class c"
                        + " JOIN pg_namespace n ON n.oid = c.relnamespace WHERE n.nspname = 'tms' AND c.relkind = 'r'"
                        + " AND c.reltuples > 1000 ORDER BY pg_total_relation_size(c.oid) DESC")) {
            while (rows.next()) {
                out.append("| ").append(rows.getString(1)).append(" | ").append(rows.getLong(2)).append(" | ")
                        .append(rows.getString(3)).append(" |\n");
            }
        }
        return out.toString();
    }

    private static String scalar(String sql) throws SQLException {
        try (Connection connection = DriverManager.getConnection(jdbcUrl, DB_USER, DB_PASSWORD);
                Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery(sql)) {
            if (!rows.next()) {
                throw new IllegalStateException("the scale dataset has no row for: " + sql);
            }
            return rows.getString(1);
        }
    }

    private static long percentile(List<Long> sorted, int p) {
        int index = (int) Math.ceil(p / 100.0 * sorted.size()) - 1;
        return sorted.get(Math.max(0, Math.min(sorted.size() - 1, index)));
    }

    private static double ms(long nanos) {
        return nanos / 1_000_000.0;
    }
}
