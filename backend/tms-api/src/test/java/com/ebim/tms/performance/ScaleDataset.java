package com.ebim.tms.performance;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The volume behind {@code docs/performance/SCALE_10K_2026-12.md}: two companies of one organisation
 * at the CLAUDE.md scale target, loaded set-based into a throwaway PostgreSQL in a couple of minutes.
 *
 * <p>Company A carries 10,000 orders a day and company B 5,000, each over {@link #DAYS} days of
 * history ending today plus tomorrow's planning pool; each has 300 vehicles (one trip per vehicle
 * per day), 1,500 customer locations, 5 warehouses and 15 carriers, with stops, assignments,
 * deliveries, events, a position trail, exceptions, notifications, messages, costs and carrier
 * invoices in proportion. The per-company SQL is {@code src/test/resources/perf/scale_dataset.sql}.
 *
 * <p>This is test data for a database that is thrown away afterwards (Testcontainers, or a loopback
 * container started for the purpose). It is never a migration and it never reaches a shared or remote
 * database: {@link ScaleEndpointsPerformanceTest} refuses a non-loopback URL.
 */
public final class ScaleDataset {

    public static final ZoneId LIMA = ZoneId.of("America/Lima");
    public static final int DAYS = 30;
    public static final int VEHICLES = 300;
    public static final int CUSTOMER_LOCATIONS = 1500;

    public static final UUID ORGANIZATION = UUID.fromString("5ca1e000-0000-4000-8000-000000000001");
    public static final UUID COMPANY_A = UUID.fromString("5ca1e000-0000-4000-8000-0000000000a1");
    public static final UUID COMPANY_B = UUID.fromString("5ca1e000-0000-4000-8000-0000000000b1");
    /** The person every actor column names, and the one the harness signs in as (both companies). */
    public static final UUID APP_USER = UUID.fromString("5ca1e000-0000-4000-8000-0000000000e1");
    public static final UUID AUTH_USER = UUID.fromString("5ca1e000-0000-4000-8000-0000000000f1");

    public static final int ORDERS_PER_DAY_A = 10_000;
    public static final int ORDERS_PER_DAY_B = 5_000;

    private static final String SCRIPT = "/perf/scale_dataset.sql";
    private static final String SEPARATOR = "\n-- @@\n";

    private ScaleDataset() {}

    /** True when this database already holds the dataset (a reused loopback database). */
    public static boolean isLoaded(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery("SELECT count(*) FROM tms.transport_order WHERE company_id = '"
                        + COMPANY_B + "'")) {
            rows.next();
            return rows.getLong(1) > 0;
        }
    }

    /** Loads both companies and analyses every table. Returns seconds per phase, for the report. */
    public static Map<String, Long> load(Connection connection) throws SQLException {
        Map<String, Long> timings = new LinkedHashMap<>();
        LocalDate today = LocalDate.now(LIMA);
        long started = System.nanoTime();
        execute(connection, "INSERT INTO tms.organization (id, code, name) VALUES ('" + ORGANIZATION
                + "', 'SCALE-ORG', 'Scale Org')");
        execute(connection, "INSERT INTO tms.company (id, organization_id, code, name, time_zone) VALUES"
                + " ('" + COMPANY_A + "', '" + ORGANIZATION + "', 'SCALE-A', 'Scale A', 'America/Lima'),"
                + " ('" + COMPANY_B + "', '" + ORGANIZATION + "', 'SCALE-B', 'Scale B', 'America/Lima')");
        execute(connection, "INSERT INTO tms.app_user (id, auth_user_id, email, full_name) VALUES ('" + APP_USER
                + "', '" + AUTH_USER + "', 'scale.admin@example.invalid', 'Scale Admin')");
        for (UUID company : new UUID[] {COMPANY_A, COMPANY_B}) {
            execute(connection, "INSERT INTO tms.membership (app_user_id, organization_id, company_id) VALUES ('"
                    + APP_USER + "', '" + ORGANIZATION + "', '" + company + "')");
            execute(connection, "INSERT INTO tms.membership_role (membership_id, role_id) SELECT m.id, r.id"
                    + " FROM tms.membership m JOIN tms.role r ON r.code = 'COMPANY_ADMIN'"
                    + " WHERE m.app_user_id = '" + APP_USER + "' AND m.company_id = '" + company + "'");
        }
        String script = script();
        loadCompany(connection, script, COMPANY_A, "A", ORDERS_PER_DAY_A, today, "0.11");
        timings.put("company A", seconds(started));
        long b = System.nanoTime();
        loadCompany(connection, script, COMPANY_B, "B", ORDERS_PER_DAY_B, today, "0.22");
        timings.put("company B", seconds(b));
        long analyse = System.nanoTime();
        execute(connection, "VACUUM ANALYZE");
        timings.put("vacuum analyze", seconds(analyse));
        return timings;
    }

    private static void loadCompany(Connection connection, String script, UUID company, String prefix,
            int ordersPerDay, LocalDate today, String seed) throws SQLException {
        String sql = script
                .replace("{{C}}", company.toString())
                .replace("{{P}}", prefix)
                .replace("{{N}}", Integer.toString(ordersPerDay))
                .replace("{{DAYS}}", Integer.toString(DAYS))
                .replace("{{TODAY}}", today.toString())
                .replace("{{U}}", APP_USER.toString())
                .replace("{{V}}", Integer.toString(VEHICLES))
                .replace("{{L}}", Integer.toString(CUSTOMER_LOCATIONS))
                .replace("{{SEED}}", seed);
        for (String statement : sql.split(SEPARATOR)) {
            String trimmed = statement.strip();
            if (!trimmed.isEmpty() && !onlyComments(trimmed)) {
                execute(connection, trimmed);
            }
        }
    }

    private static boolean onlyComments(String block) {
        return block.lines().allMatch(line -> line.isBlank() || line.strip().startsWith("--"));
    }

    private static String script() {
        try (InputStream in = ScaleDataset.class.getResourceAsStream(SCRIPT)) {
            if (in == null) {
                throw new IllegalStateException(SCRIPT + " is not on the test classpath");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException failed) {
            throw new IllegalStateException("could not read " + SCRIPT, failed);
        }
    }

    private static long seconds(long since) {
        return (System.nanoTime() - since) / 1_000_000_000L;
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException failed) {
            throw new SQLException("scale dataset statement failed: "
                    + sql.substring(0, Math.min(200, sql.length())), failed);
        }
    }
}
