package com.ebim.tms.database;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.orders.application.CashOnDeliveryService;
import com.ebim.tms.orders.application.TrackingLinkView;
import com.ebim.tms.planning.application.CodViews;
import com.ebim.tms.planning.application.CollectionTaskViews;
import com.ebim.tms.planning.application.IncidentEvidenceService;
import com.ebim.tms.planning.application.SequenceOptimizationView;
import com.ebim.tms.planning.application.TripWarehouseView;
import com.ebim.tms.settlement.domain.tax.WithholdingKind;
import com.ebim.tms.shared.reference.LogisticsDocumentType;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * An enum read from its column by hand - {@code Enum.valueOf(row.kind())} when a view is built - declares exactly
 * what the column's {@code CHECK} admits.
 *
 * <p>{@link PersistedEnumConstraintTest} finds {@code @Enumerated} columns by reflection and cannot see these: the
 * column is a {@code String} in its entity or its JDBC row, and becomes an enum only where the contract publishes it
 * (ADR-049). A value the database admits and the enum lacks would answer 500 to whoever opens the screen.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
class HandReadEnumConstraintTest {

    private static String jdbcUrl;

    @BeforeAll
    static void migrate() {
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_hand_read_enum_guard");
    }

    static Stream<Arguments> columns() {
        return Stream.of(
                Arguments.of("ck_trip_sequence_source", "sequence_source",
                        SequenceOptimizationView.ChangeSource.class),
                Arguments.of("ck_warehouse_milestone_type", "milestone_type", TripWarehouseView.MilestoneType.class),
                Arguments.of("ck_cod_collection_kind", "kind", CodViews.CollectionKind.class),
                Arguments.of("ck_cod_collection_source", "source", CodViews.CollectionSource.class),
                Arguments.of("ck_cod_handover_status", "status", CodViews.HandoverStatus.class),
                Arguments.of("ck_collection_task_document_type", "document_type",
                        CollectionTaskViews.DocumentType.class),
                Arguments.of("ck_collection_task_source", "source", CollectionTaskViews.TaskSource.class),
                Arguments.of("ck_collection_task_assignment", "assignment_source",
                        CollectionTaskViews.AssignmentSource.class),
                Arguments.of("ck_trip_exception_evidence_type", "evidence_type",
                        IncidentEvidenceService.IncidentEvidenceType.class),
                Arguments.of("ck_logistics_document_type", "document_type", LogisticsDocumentType.class),
                Arguments.of("ck_order_cash_on_delivery_source", "source",
                        CashOnDeliveryService.Source.class),
                Arguments.of("ck_tracking_link_issued_for", "issued_for", TrackingLinkView.IssuedFor.class),
                Arguments.of("ck_company_tax_withholding_setting_kind", "kind", WithholdingKind.class));
    }

    @ParameterizedTest(name = "{0}: {2}")
    @MethodSource("columns")
    void theEnumDeclaresWhatTheCheckAdmits(String constraint, String column, Class<? extends Enum<?>> type)
            throws SQLException {
        Set<String> declared = Arrays.stream(type.getEnumConstants()).map(Enum::name)
                .collect(Collectors.toCollection(TreeSet::new));

        assertThat(admitted(constraint, column))
                .as("%s against %s", constraint, type.getName())
                .isEqualTo(declared);
    }

    /** The values of {@code column = ANY (ARRAY[...])} inside the constraint: some of them name other columns too. */
    private static Set<String> admitted(String constraint, String column) throws SQLException {
        try (Connection connection = PostgresTestDatabase.connect(jdbcUrl);
                PreparedStatement statement = connection.prepareStatement("""
                        SELECT pg_get_constraintdef(c.oid) FROM pg_constraint c
                        JOIN pg_namespace n ON n.oid = c.connamespace
                        WHERE n.nspname = 'tms' AND c.conname = ?
                        """)) {
            statement.setString(1, constraint);
            try (ResultSet rows = statement.executeQuery()) {
                assertThat(rows.next()).as("constraint %s exists", constraint).isTrue();
                String definition = rows.getString(1);
                Matcher list = Pattern.compile("\\b" + column + "\\b\\)?(?:::text)? = ANY \\(+ARRAY\\[(.*?)]")
                        .matcher(definition);
                assertThat(list.find()).as("%s lists the values of %s: %s", constraint, column, definition).isTrue();
                Matcher value = Pattern.compile("'([^']+)'").matcher(list.group(1));
                return value.results().map(found -> found.group(1)).collect(Collectors.toCollection(TreeSet::new));
            }
        }
    }
}
