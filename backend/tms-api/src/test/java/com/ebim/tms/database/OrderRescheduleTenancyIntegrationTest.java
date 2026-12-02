package com.ebim.tms.database;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

/**
 * {@code tms.order_reschedule} (V95, ADR-043) under the runtime role: a company reads only its own history,
 * cannot write into another company's, cannot update or delete a row (append-only), and a carrier-portal
 * transaction reads none of it.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
class OrderRescheduleTenancyIntegrationTest {

    private static final String INSUFFICIENT_PRIVILEGE = "42501";

    private static final UUID ORGANIZATION = UUID.fromString("95000000-0000-4000-8000-0000000000a0");
    private static final UUID COMPANY_A = UUID.fromString("95000000-0000-4000-8000-0000000000a1");
    private static final UUID COMPANY_B = UUID.fromString("95000000-0000-4000-8000-0000000000b1");
    private static final UUID USER = UUID.fromString("95000000-0000-4000-8000-0000000000e1");
    private static final UUID ORDER_A = UUID.fromString("95000000-0000-4000-8000-0000000000a5");
    private static final UUID ORDER_B = UUID.fromString("95000000-0000-4000-8000-0000000000b5");

    private static String jdbcUrl;

    private Connection connection;

    @BeforeAll
    static void migrateAndSeed() throws SQLException {
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_order_reschedule_rls");
        try (Connection owner = PostgresTestDatabase.connect(jdbcUrl);
                Statement statement = owner.createStatement()) {
            statement.execute("INSERT INTO tms.organization (id, code, name) VALUES ('" + ORGANIZATION
                    + "', 'RSR-RLS', 'Reschedule RLS')");
            statement.execute("INSERT INTO tms.company (id, organization_id, code, name) VALUES ('" + COMPANY_A
                    + "', '" + ORGANIZATION + "', 'RSR-RLS-A', 'A'), ('" + COMPANY_B + "', '" + ORGANIZATION
                    + "', 'RSR-RLS-B', 'B')");
            statement.execute("INSERT INTO tms.app_user (id, auth_user_id, email, full_name) VALUES ('" + USER
                    + "', gen_random_uuid(), 'rsr.rls@example.invalid', 'RLS user')");
            for (UUID[] pair : new UUID[][] { { COMPANY_A, ORDER_A }, { COMPANY_B, ORDER_B } }) {
                String origin = location(statement, pair[0], "ORIGIN");
                String destination = location(statement, pair[0], "DESTINATION");
                statement.execute("INSERT INTO tms.transport_order (id, company_id, order_number, origin_id,"
                        + " destination_id, service_date, status) VALUES ('" + pair[1] + "', '" + pair[0]
                        + "', 'TO-RLS-" + pair[1].toString().substring(34) + "', '" + origin + "', '" + destination
                        + "', DATE '2027-01-10', 'READY_FOR_PLANNING')");
                statement.execute("INSERT INTO tms.order_reschedule (company_id, order_id, from_service_date,"
                        + " to_service_date, reason_code, created_by) VALUES ('" + pair[0] + "', '" + pair[1]
                        + "', DATE '2027-01-09', DATE '2027-01-10', 'NO_STOCK', '" + USER + "')");
            }
        }
    }

    private static String location(Statement statement, UUID company, String role) throws SQLException {
        String code = ("RLS-" + role + "-" + company.toString().substring(34)).toUpperCase(java.util.Locale.ROOT);
        try (ResultSet created = statement.executeQuery("INSERT INTO tms.location (company_id, code, name) VALUES ('"
                + company + "', '" + code + "', '" + code + "') RETURNING id")) {
            created.next();
            String id = created.getString(1);
            statement.execute("INSERT INTO tms.location_role (location_id, role) VALUES ('" + id + "', '" + role + "')");
            return id;
        }
    }

    @BeforeEach
    void openTransaction() throws SQLException {
        connection = PostgresTestDatabase.connect(jdbcUrl);
        connection.setAutoCommit(false);
    }

    @AfterEach
    void rollback() throws SQLException {
        connection.rollback();
        connection.close();
    }

    @Test
    @DisplayName("an unfiltered read returns only the scoped company's history")
    void readsAreScoped() throws SQLException {
        actAs(COMPANY_A, null);
        assertThat(single("SELECT count(*) FROM tms.order_reschedule")).isEqualTo(1);
        assertThat(single("SELECT count(*) FROM tms.order_reschedule WHERE order_id = '" + ORDER_B + "'")).isZero();
    }

    @Test
    @DisplayName("a row cannot be written into another company")
    void insertsCannotTargetAnotherCompany() throws SQLException {
        actAs(COMPANY_A, null);
        SQLException refusal = catchThrowableOfType(SQLException.class, () -> {
            try (Statement statement = connection.createStatement()) {
                statement.execute("INSERT INTO tms.order_reschedule (company_id, order_id, from_service_date,"
                        + " to_service_date, reason_code, created_by) VALUES ('" + COMPANY_B + "', '" + ORDER_B
                        + "', DATE '2027-01-10', DATE '2027-01-11', 'NO_STOCK', '" + USER + "')");
            }
        });
        assertThat((Throwable) refusal).isNotNull();
        assertThat(refusal.getSQLState()).isEqualTo(INSUFFICIENT_PRIVILEGE);
    }

    @Test
    @DisplayName("the history is append-only: the runtime role may not update or delete it")
    void historyIsAppendOnly() throws SQLException {
        actAs(COMPANY_A, null);
        SQLException refusal = catchThrowableOfType(SQLException.class, () -> {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("DELETE FROM tms.order_reschedule");
            }
        });
        assertThat(refusal.getSQLState()).isEqualTo(INSUFFICIENT_PRIVILEGE);
    }

    @Test
    @DisplayName("a carrier-portal transaction reads none of the history")
    void carrierSeesNothing() throws SQLException {
        actAs(COMPANY_A, UUID.randomUUID());
        assertThat(single("SELECT count(*) FROM tms.order_reschedule")).isZero();
    }

    /** What {@code TenantScopedDataSource} does; a carrier id makes it a carrier-portal transaction. */
    private void actAs(UUID companyId, UUID carrierId) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("SELECT set_config('tms.company_id', '" + companyId + "', false)");
            if (carrierId != null) {
                statement.execute("SELECT set_config('tms.carrier_id', '" + carrierId + "', false)");
            }
            statement.execute("SET ROLE tms_app");
        }
    }

    private long single(String sql) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet rows = statement.executeQuery(sql)) {
            rows.next();
            return rows.getLong(1);
        }
    }
}
