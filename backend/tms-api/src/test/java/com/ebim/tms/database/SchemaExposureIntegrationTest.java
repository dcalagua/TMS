package com.ebim.tms.database;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

/**
 * Proves the exposure decision documented in {@code docs/security/RLS_STRATEGY.md}: the
 * {@code tms} schema is backend-only, nobody but its owner and the non-owner runtime role
 * holds a privilege on it, and Row Level Security is enabled on every table - with tenant
 * policies on business data (ADR-005) and none at all for the Supabase API roles, so any
 * accidental exposure denies instead of leaking.
 *
 * <p>The Supabase API roles ({@code anon}, {@code authenticated}) do not exist on a plain
 * PostgreSQL container, so the tests create them and then assert that the schema still
 * refuses them. That reproduces the platform situation instead of assuming it.
 */
@EnabledIf(value = DockerAvailability.CONDITION, disabledReason = DockerAvailability.DISABLED_REASON)
class SchemaExposureIntegrationTest {

    private static final String INSUFFICIENT_PRIVILEGE = "42501";

    private static final List<String> APPLICATION_TABLES = List.of(
            "app_user", "organization", "company", "role", "permission",
            "role_permission", "membership", "membership_role", "origin", "zone",
            "location", "location_role", "location_frequency",
            "destination", "frequency", "frequency_weekly_rule", "frequency_exception",
            "route", "route_stop", "carrier", "vehicle_type", "vehicle",
            "transport_order", "transport_order_line", "order_import_batch",
            "integration_client", "integration_client_scope", "integration_request",
            "own_fleet_cost_profile",
            "planning_run", "trip", "trip_stop", "trip_order_assignment",
            "shipment_outbox_event", "import_batch",
            // Append-only logs: SELECT and INSERT only, UPDATE/DELETE revoked from tms_app.
            "audit_event", "transport_event", "delivery_evidence",
            "driver", "trip_exception", "order_delivery", "tracking_position",
            "rate_card", "trip_cost", "trip_cost_component", "trip_tender", "notification",
            // V34: the one settings row per company. V35: outbound webhooks.
            "company_settings", "webhook_subscription", "webhook_subscription_event",
            "webhook_delivery", "webhook_delivery_attempt",
            // V38: the routing cache. A cache rather than a record - rows are disposable and
            // tms_app may DELETE them - but company-scoped like everything else, because the
            // coordinates that key it are a tenant's master data.
            "travel_estimate",
            // V40: the tender waterfall and its ranked candidates. No DELETE grant: who was offered
            // a shipment, and in what order, is exactly what a carrier disputing a rate asks for.
            "tender_waterfall", "tender_waterfall_candidate",
            // V41: dock scheduling. The appointment has no DELETE grant - who booked which door and
            // what happened is what a carrier disputing a detention charge asks for; it is
            // cancelled, never removed. The three master tables are ordinary master data.
            "location_resource", "resource_calendar", "resource_blocked_slot", "appointment",
            // V42: fleet availability. Both carry a DELETE grant, unlike the appointment: lifting a
            // block is not an operational outcome to keep, it is a correction, and the decision
            // survives on the audit trail (RESOURCE_BLOCKED / RESOURCE_RELEASED).
            "resource_unavailability", "driver_shift",
            // V45: what arrived, per order line. No DELETE grant, matching order_delivery itself -
            // what was signed for is a commercial fact somebody may be invoiced or credited
            // against, so a line entered by mistake is corrected to zero and never erased.
            "order_delivery_line",
            // V46: freight audit. The approval and the export carry no UPDATE or DELETE grant - a
            // record of a decision that can be edited is not a record, and an export that can be
            // deleted is an obligation somebody can make disappear.
            "carrier_invoice", "carrier_invoice_line", "tolerance_policy", "freight_match",
            "freight_discrepancy", "settlement_approval", "payable_export",
            // V65: freight accruals (ADR-023). The movements are append-only by grant and by trigger.
            "freight_accrual", "freight_accrual_entry", "gl_account_mapping",
            // V67: payable payments (ADR-023 section 2). A payment is append-only by grant and by
            // trigger; a person's request is decided, never deleted.
            "carrier_payment", "carrier_payment_request",
            // V66: the withholdings of a document (ADR-027) - figures frozen by trigger, never deleted -
            // and a company's per-kind tax overrides, replaced whole by a PUT.
            "carrier_invoice_withholding", "company_tax_withholding_setting",
            // V68: cost to serve (ADR-026). The rows are append-only; a run is only ever superseded.
            "trip_cost_allocation_run", "trip_cost_allocation",
            // V71: freight claims. A claim is cancelled or closed, never deleted; its evidence is
            // append-only; its lines are rewritten whole while it is OPEN.
            "freight_claim", "freight_claim_line", "freight_claim_evidence",
            // V47: a driver and vehicle's day. Both take the full grant - a day is rewritten all
            // morning as shipments are added, dropped and reordered.
            "work_assignment", "work_assignment_trip",
            // V53: what a warehouse system reported (ADR-013).
            "external_dispatch", "external_dispatch_order", "warehouse_milestone",
            // V51: MasterAdmin provisioning. Owner connection only - tms_app holds no grant and a
            // deny-all policy - and write-once by trigger.
            "platform_provisioning_request", "platform_provisioning_audit",
            // V54: holds on an order (ADR-014). Lifted, never deleted - no DELETE grant.
            "order_hold",
            // V74: customer tracking links (ADR-029). Revoked, never deleted; only revocation and the
            // view counter are updatable (column grants).
            "tracking_link",
            // V77: the AI usage ledger (ADR-035). Append-only: SELECT and INSERT only.
            "ai_usage",
            // V84: the fitted delay-risk model (ADR-036). One row per company, replaced by each fit.
            "delay_risk_model",
            // V55: the documents that travel with orders (ADR-015).
            "logistics_document", "logistics_document_order",
            // V69: the destinatarios of a guide (ADR-028).
            "logistics_document_recipient",
            // V57: document delivery tracking (ADR-018).
            "document_delivery", "document_delivery_order", "document_delivery_event",
            "document_delivery_evidence",
            // V70: the Idempotency-Key of each carrier-portal execution action. Append-only.
            "portal_action_receipt",
            // V82: driver app parity - the trip chat, the load check and field location proposals.
            "trip_message", "trip_load_check", "trip_load_check_line", "location_position_proposal",
            // V59: the warehouse's material profiles (ADR-022).
            "material_profile",
            // V61: order cancellation with the warehouse (ADR-025 section 4).
            "business_outbox_event", "warehouse_order_event",
            // V72: fleet compliance documents, their policy and the alert window. Deactivated, never deleted.
            "fleet_document", "fleet_document_policy", "fleet_compliance_settings",
            // V80: customer notifications (ADR-032) and the delivery survey (ADR-029 addendum).
            "customer_notification_policy", "order_notification_contact", "customer_notification",
            "delivery_survey",
            // V88: driver push (ADR-039) and the videos of an incident (ADR-020 addendum).
            "push_device", "driver_push", "trip_exception_evidence",
            // V85: GPS vendor connections and their device mapping (ADR-007 addendum). Configuration: the
            // full grant - a connection is removed, a mapping is replaced whole.
            "gps_provider_connection", "gps_device_mapping",
            // V87: order connectors (ADR-038). Switched off, never deleted; events are updated, never deleted.
            "order_connector", "order_connector_event",
            // V86: the tracking widget and its per-order brute-force brake (ADR-029 addendum 2).
            "tracking_widget", "tracking_widget_lockout",
            // V93: cash on delivery (ADR-041) - an order's terms, the append-only collections and the
            // driver's cash hand-over.
            "order_cash_on_delivery", "cod_collection", "cod_handover",
            // V94: order types and per-origin shipment numbering (ADR-042).
            "order_type", "origin_shipment_numbering",
            // V95: the reschedule history of an order (ADR-043).
            "order_reschedule",
            // V97: the driver's stop order proposals (ADR-045).
            "stop_sequence_proposal",
            // V98: collection tasks - debts collected at a stop without a delivery (ADR-046).
            "collection_task",
            // V99: the trip execution review (ADR-047). Derived and replaced whole: the full grant.
            "trip_execution_review", "trip_execution_finding",
            // V56: MasterAdmin commercial entitlements. Same posture as V51 - owner only, tms_app holds
            // no grant and a deny-all policy; the scoped read goes through a SECURITY DEFINER function.
            "platform_entitlement_applied", "platform_entitlement_audit", "platform_entitlement_jti",
            "platform_entitlement_mode", "platform_entitlement_mode_event", "platform_entitlement_shadow_diff",
            // V58: MasterAdmin operational lifecycle (ADR-021). Same posture as V56 - owner only, tms_app
            // holds no grant and a deny-all policy; the scoped reads go through SECURITY DEFINER functions.
            "platform_tenant_lifecycle", "platform_tenant_lifecycle_audit");

    /**
     * The tables whose rows belong to a company and are therefore filtered by RLS for the
     * runtime role (ADR-005). Identity and authorization-catalogue tables are excluded on
     * purpose: they are read before a company scope exists, so they carry the explicit
     * {@code p_backend_managed} policy instead.
     *
     * <p>{@code audit_event} (V22), {@code transport_event} (V27) and {@code delivery_evidence}
     * (V28) are absent for a different reason and are not an omission: all three are append-only,
     * so instead of one {@code FOR ALL} policy they carry {@code p_tenant_company_scope_select} and
     * {@code p_tenant_company_scope_insert}. The query below matches the exact name, so they
     * cannot appear in its result - {@link #everyCompanyColumnIsPoliced()} is what covers them.
     */
    private static final List<String> TENANT_SCOPED_TABLES = List.of(
            "origin", "zone", "location", "location_role", "location_frequency",
            "destination", "frequency", "frequency_weekly_rule",
            "frequency_exception", "route", "route_stop", "carrier", "vehicle_type", "vehicle",
            "transport_order", "transport_order_line", "order_import_batch",
            "integration_client", "integration_client_scope", "integration_request",
            "own_fleet_cost_profile",
            "planning_run", "trip", "trip_stop", "trip_order_assignment",
            "shipment_outbox_event", "import_batch", "driver", "trip_exception",
            "order_delivery", "tracking_position", "rate_card", "trip_cost", "trip_cost_component",
            "trip_tender", "notification",
            "company_settings", "webhook_subscription", "webhook_subscription_event",
            "webhook_delivery", "webhook_delivery_attempt", "travel_estimate",
            "tender_waterfall", "tender_waterfall_candidate",
            "location_resource", "resource_calendar", "resource_blocked_slot", "appointment",
            "resource_unavailability", "driver_shift",
            "order_delivery_line",
            // V46: freight audit. The approval and the export carry no UPDATE or DELETE grant - a
            // record of a decision that can be edited is not a record, and an export that can be
            // deleted is an obligation somebody can make disappear.
            "carrier_invoice", "carrier_invoice_line", "tolerance_policy", "freight_match",
            "freight_discrepancy", "settlement_approval", "payable_export",
            // V65: freight accruals (ADR-023). The movements are append-only by grant and by trigger.
            "freight_accrual", "freight_accrual_entry", "gl_account_mapping",
            // V67: payable payments (ADR-023 section 2). A payment is append-only by grant and by
            // trigger; a person's request is decided, never deleted.
            "carrier_payment", "carrier_payment_request",
            // V66: the withholdings of a document (ADR-027) - figures frozen by trigger, never deleted -
            // and a company's per-kind tax overrides, replaced whole by a PUT.
            "carrier_invoice_withholding", "company_tax_withholding_setting",
            // V68: cost to serve (ADR-026). The rows are append-only; a run is only ever superseded.
            "trip_cost_allocation_run", "trip_cost_allocation",
            // V71: freight claims. A claim is cancelled or closed, never deleted; its evidence is
            // append-only; its lines are rewritten whole while it is OPEN.
            "freight_claim", "freight_claim_line", "freight_claim_evidence",
            // V47: a driver and vehicle's day. Both take the full grant - a day is rewritten all
            // morning as shipments are added, dropped and reordered.
            "work_assignment", "work_assignment_trip",
            // V53: what a warehouse system reported (ADR-013).
            "external_dispatch", "external_dispatch_order", "warehouse_milestone",
            // V54: holds on an order (ADR-014).
            "order_hold",
            // V74: customer tracking links (ADR-029).
            "tracking_link",
            // V77: the AI usage ledger (ADR-035).
            "ai_usage",
            // V84: the fitted delay-risk model (ADR-036).
            "delay_risk_model",
            // V55: the documents that travel with orders (ADR-015).
            "logistics_document", "logistics_document_order",
            // V69: the destinatarios of a guide (ADR-028).
            "logistics_document_recipient",
            // V57: document delivery tracking (ADR-018).
            "document_delivery", "document_delivery_order", "document_delivery_event",
            "document_delivery_evidence",
            // V70's portal_action_receipt is not here: append-only, its tenant policy is split into
            // p_tenant_company_scope_select / _insert like transport_event's.
            // V82: driver app parity.
            "trip_message", "trip_load_check", "trip_load_check_line", "location_position_proposal",
            // V59: the warehouse's material profiles (ADR-022).
            "material_profile",
            // V61: order cancellation with the warehouse (ADR-025 section 4).
            "business_outbox_event", "warehouse_order_event",
            // V72: fleet compliance documents (and a carrier session sees none of them).
            "fleet_document", "fleet_document_policy", "fleet_compliance_settings",
            // V80: customer notifications and the delivery survey.
            "customer_notification_policy", "order_notification_contact", "customer_notification",
            "delivery_survey",
            // V88: driver push devices and outbox, and the videos of an incident.
            "push_device", "driver_push", "trip_exception_evidence",
            // V85: GPS vendor connections (and a carrier session sees none of them).
            "gps_provider_connection", "gps_device_mapping",
            // V87: order connectors (ADR-038).
            "order_connector", "order_connector_event",
            // V86: the tracking widget and its lockout.
            "tracking_widget", "tracking_widget_lockout",
            // V93: cash on delivery (ADR-041).
            "order_cash_on_delivery", "cod_collection", "cod_handover",
            // V94: order types and per-origin shipment numbering (ADR-042).
            "order_type", "origin_shipment_numbering",
            // V95: the reschedule history of an order (ADR-043).
            "order_reschedule",
            // V97: the driver's stop order proposals (ADR-045).
            "stop_sequence_proposal",
            // V98: collection tasks (ADR-046).
            "collection_task",
            // V99: the trip execution review (ADR-047; a carrier session sees none of it).
            "trip_execution_review", "trip_execution_finding");

    /**
     * The only tables allowed to carry a {@code company_id} and <em>not</em> the tenant policy.
     *
     * <p>{@code membership} is the join between an {@code app_user} and a company, and it is read
     * by {@code PrincipalResolutionService} in order to <em>decide</em> which companies the caller
     * may select - before any company scope exists. A tenant policy on it would make
     * authentication impossible, so it carries {@code p_backend_managed} like the rest of the
     * identity tables (V13 section 5).
     *
     * <p>{@code platform_tenant} and {@code platform_provisioning} (V51) are control-plane tables:
     * they map an EBIM MasterAdmin tenant to a TMS organization and company, so by their nature they
     * list every tenant, and a per-tenant policy would make the mapping unreadable by the only
     * caller that needs it. What keeps them safe is not a policy but the grant: V51 revokes
     * <em>all</em> privileges on both from {@code tms_app}, so the role every company-scoped request
     * runs as cannot read them at all. Provisioning writes on the owner connection because it runs
     * before any company exists.
     */
    private static final List<String> COMPANY_COLUMN_WITHOUT_TENANT_POLICY = List.of("membership",
            // V51: records which company a MasterAdmin provisioning created. Written before any company
            // scope exists and never reachable by tms_app (no grant, deny-all policy) - the tenant
            // policy would have nothing to protect and would make the row unwritable.
            "platform_provisioning_request");

    private static String jdbcUrl;

    private Connection connection;

    @BeforeAll
    static void migrate() {
        jdbcUrl = PostgresTestDatabase.createMigratedDatabase("tms_exposure");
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
    @DisplayName("every application table exists and has Row Level Security enabled")
    void rowLevelSecurityIsEnabledEverywhere() throws SQLException {
        List<String> withoutRls = strings("""
                SELECT c.relname
                FROM pg_class c
                WHERE c.relnamespace = 'tms'::regnamespace
                  AND c.relkind = 'r'
                  AND c.relname <> 'flyway_schema_history'
                  AND NOT c.relrowsecurity
                ORDER BY 1
                """);

        assertThat(withoutRls).as("tables missing ENABLE ROW LEVEL SECURITY").isEmpty();
        assertThat(strings("""
                SELECT c.relname FROM pg_class c
                WHERE c.relnamespace = 'tms'::regnamespace AND c.relkind = 'r' AND c.relrowsecurity
                ORDER BY 1
                """)).containsExactlyInAnyOrderElementsOf(APPLICATION_TABLES);
    }

    @Test
    @DisplayName("the migrating role may actually SET ROLE tms_app, not merely administer it")
    void theRuntimeRoleCanBeEntered() throws SQLException {
        // Since PostgreSQL 16 creating a role grants ADMIN OPTION but not the SET option, so
        // this is not implied by V13 having created tms_app. The distinction is invisible on a
        // superuser connection - and the Testcontainers user is one - which is precisely why it
        // is asserted on the catalogue rather than by attempting SET ROLE and seeing it pass.
        assertThat(bool("""
                SELECT m.set_option
                FROM pg_auth_members m
                JOIN pg_roles r ON r.oid = m.roleid
                JOIN pg_roles g ON g.oid = m.member
                WHERE r.rolname = 'tms_app' AND g.rolname = current_user
                """))
                .as("without the SET option the backend cannot enter the runtime role, and "
                        + "every company-scoped request fails with 'permission denied to set "
                        + "role tms_app' on any cluster where it is not a superuser")
                .isTrue();
    }

    @Test
    @DisplayName("every company-scoped table carries the tenant policy (ADR-005)")
    void businessTablesCarryTheTenantPolicy() throws SQLException {
        assertThat(strings("""
                SELECT tablename FROM pg_policies
                WHERE schemaname = 'tms' AND policyname = 'p_tenant_company_scope'
                ORDER BY 1
                """))
                .as("a company-scoped table without a tenant policy is readable across "
                        + "tenants by the runtime role; add the policy in the migration that "
                        + "creates the table")
                .containsExactlyInAnyOrderElementsOf(TENANT_SCOPED_TABLES);
    }

    /**
     * The self-maintaining half of the guard above.
     *
     * <p>{@link #businessTablesCarryTheTenantPolicy()} compares against a hand-written list, which
     * is precise but only as current as the last person to edit it - and a list that goes stale
     * while Docker is unavailable stops guarding anything, silently. This test asks PostgreSQL the
     * structural question instead: <em>every</em> table carrying a {@code company_id} must carry
     * the tenant policy, whatever it is called and whenever it was added. A table introduced in
     * some future migration that forgets its policy fails here without anyone remembering to
     * update a constant.
     */
    @Test
    @DisplayName("any table with a company_id carries the tenant policy, list or no list (ADR-005)")
    void everyCompanyColumnIsPoliced() throws SQLException {
        List<String> unpoliced = strings("""
                SELECT c.relname
                FROM pg_class c
                JOIN pg_attribute a ON a.attrelid = c.oid AND a.attname = 'company_id'
                                   AND a.attnum > 0 AND NOT a.attisdropped
                WHERE c.relnamespace = 'tms'::regnamespace
                  AND c.relkind = 'r'
                  AND NOT EXISTS (SELECT 1 FROM pg_policies p
                                   WHERE p.schemaname = 'tms' AND p.tablename = c.relname
                                     -- LIKE, not '=': an append-only table splits the policy into
                                     -- p_tenant_company_scope_select and _insert because it has no
                                     -- UPDATE/DELETE grant left for a FOR ALL policy to guard
                                     -- (tms.audit_event V22, tms.transport_event V27). The filter
                                     -- the tenant predicate applies is identical either way, which
                                     -- is what this test is actually asking about.
                                     AND p.policyname LIKE 'p_tenant_company_scope%')
                ORDER BY 1
                """);

        assertThat(unpoliced)
                .as("a table storing a company_id without p_tenant_company_scope is readable "
                        + "across tenants by the runtime role; add the policy in the migration "
                        + "that creates the table, or justify it in "
                        + "COMPANY_COLUMN_WITHOUT_TENANT_POLICY")
                .containsExactlyInAnyOrderElementsOf(COMPANY_COLUMN_WITHOUT_TENANT_POLICY);
    }

    /**
     * No table may be left with RLS enabled and no policy at all. That combination denies every
     * row to {@code tms_app}, so it does not leak - but it breaks the feature instead, and it
     * would do so only on a deployment where the runtime role is actually entered. Failing here
     * turns a production-only outage into a test failure.
     */
    @Test
    @DisplayName("every table carries exactly one of the two policies - none is left policy-less")
    void noTableIsLeftWithoutAPolicy() throws SQLException {
        assertThat(strings("""
                SELECT c.relname
                FROM pg_class c
                WHERE c.relnamespace = 'tms'::regnamespace
                  AND c.relkind = 'r'
                  AND c.relname <> 'flyway_schema_history'
                  AND NOT EXISTS (SELECT 1 FROM pg_policies p
                                   WHERE p.schemaname = 'tms' AND p.tablename = c.relname)
                ORDER BY 1
                """))
                .as("RLS is enabled on every table, so a table with no policy reads zero rows "
                        + "for the runtime role: add p_tenant_company_scope for business data or "
                        + "p_backend_managed for the identity catalogue")
                .isEmpty();
    }

    /**
     * The carrier portal (ADR-018) runs as {@code tms_app} with {@code tms.current_carrier_id()} set.
     * Every settlement and finance table carries a RESTRICTIVE {@code p_carrier_scope}: its own
     * invoices and payments for a carrier, nothing of the office's internals. A finance table added
     * without one would be readable from a carrier session; this names it.
     */
    @Test
    @DisplayName("every settlement and finance table carries the restrictive carrier policy (ADR-018)")
    void financeTablesCarryTheCarrierPolicy() throws SQLException {
        assertThat(strings("""
                SELECT t.name
                FROM unnest(ARRAY['carrier_invoice', 'carrier_invoice_line', 'settlement_approval',
                                  'carrier_payment', 'carrier_payment_request', 'freight_match',
                                  'freight_discrepancy', 'payable_export', 'freight_accrual',
                                  'freight_accrual_entry', 'gl_account_mapping', 'trip_cost_allocation_run',
                                  'trip_cost_allocation']) AS t(name)
                WHERE NOT EXISTS (SELECT 1 FROM pg_policies p
                                   WHERE p.schemaname = 'tms' AND p.tablename = t.name
                                     AND p.policyname = 'p_carrier_scope' AND p.permissive = 'RESTRICTIVE')
                ORDER BY 1
                """))
                .as("a carrier session must not read the office's finance figures")
                .isEmpty();
    }

    /**
     * V70: the execution tables a carrier session now reads and writes from the portal carry the
     * same RESTRICTIVE {@code p_carrier_scope} as the trip they belong to. One left without it would
     * let a carrier session read - or write against - another carrier's deliveries and evidence.
     */
    @Test
    @DisplayName("every execution table the portal touches carries the restrictive carrier policy (V70)")
    void executionTablesCarryTheCarrierPolicy() throws SQLException {
        assertThat(strings("""
                SELECT t.name
                FROM unnest(ARRAY['trip', 'trip_stop', 'trip_order_assignment', 'order_delivery',
                                  'order_delivery_line', 'delivery_evidence', 'transport_event',
                                  'trip_exception', 'portal_action_receipt', 'trip_message',
                                  'trip_load_check', 'trip_load_check_line',
                                  'location_position_proposal',
                                  -- V81 (ADR-033): the portal writes the phone's position.
                                  'tracking_position',
                                  -- V88: the portal registers phones and attaches incident videos.
                                  'push_device', 'trip_exception_evidence',
                                  -- V93: the portal reads the order's COD terms and records collections.
                                  'order_cash_on_delivery', 'cod_collection', 'cod_handover',
                                  -- V97 (ADR-045): the driver's stop order proposals.
                                  'stop_sequence_proposal',
                                  -- V98: the portal reads its trips' collection tasks (ADR-046).
                                  'collection_task']) AS t(name)
                WHERE NOT EXISTS (SELECT 1 FROM pg_policies p
                                   WHERE p.schemaname = 'tms' AND p.tablename = t.name
                                     AND p.policyname = 'p_carrier_scope' AND p.permissive = 'RESTRICTIVE')
                ORDER BY 1
                """))
                .as("a carrier session must see and write only its own carrier's execution rows")
                .isEmpty();
    }

    @Test
    @DisplayName("no policy is granted to the Supabase API roles: the Data API stays denied")
    void policiesTargetTheRuntimeRoleOnly() throws SQLException {
        assertThat(strings("""
                SELECT DISTINCT unnest(roles)::text FROM pg_policies WHERE schemaname = 'tms'
                ORDER BY 1
                """))
                .as("V13 grants tenant access to the non-owner runtime role only; a policy "
                        + "naming anon/authenticated/service_role - or PUBLIC - would open the "
                        + "Data API path that ADR-004 closes")
                .containsExactly("tms_app");
    }

    @Test
    @DisplayName("RLS is not forced, so the owning application role keeps working by design")
    void rlsIsNotForcedForTheOwner() throws SQLException {
        assertThat(strings("""
                SELECT relname FROM pg_class
                WHERE relnamespace = 'tms'::regnamespace AND relkind = 'r' AND relforcerowsecurity
                ORDER BY 1
                """))
                .as("forcing RLS would lock out the backend connection, whose authorization is "
                        + "Spring Boot's responsibility (architecture section 4.2)")
                .isEmpty();
    }

    /**
     * The verbs the schema says it withholds from the runtime role are actually withheld.
     *
     * <p>This class listed every one of these narrowings in a comment for versions on end and
     * asserted none of them, and the narrowings were not real: V13's
     * {@code ALTER DEFAULT PRIVILEGES ... GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES} fires
     * at {@code CREATE TABLE} time, so a later {@code GRANT SELECT, INSERT ON tms.x TO tms_app}
     * adds nothing and takes nothing away. Only V22, V23, V27, V28 and V29 wrote the
     * {@code REVOKE} that does the work; eleven other tables stopped at the {@code GRANT}, and
     * {@code tms.role}/{@code tms.permission}/{@code tms.role_permission} never narrowed at all
     * despite being read-only reference data whose policy is {@code USING (true)}.
     *
     * <p>V50 issued every missing revocation. Asked of {@code has_table_privilege} rather than of
     * the migration text, this is the assertion that cannot be satisfied by a comment.
     * {@code MigrationConventionTest.everyNarrowedGrantIsBackedByARevoke()} is the same rule held
     * textually, for the machines where this class is skipped.
     */
    @Test
    @DisplayName("the runtime role holds only the verbs the schema grants it (V50)")
    void theRuntimeRoleHoldsOnlyTheVerbsItIsGranted() throws SQLException {
        // table -> the verbs tms_app must NOT hold. Everything else keeps all four.
        var withheld = new java.util.LinkedHashMap<String, List<String>>();
        // Append-only logs and records of a decision (V22, V27, V28, V46, V50).
        withheld.put("audit_event", List.of("UPDATE", "DELETE"));
        withheld.put("transport_event", List.of("UPDATE", "DELETE"));
        withheld.put("delivery_evidence", List.of("UPDATE", "DELETE"));
        withheld.put("shipment_outbox_event", List.of("UPDATE", "DELETE"));
        withheld.put("webhook_delivery_attempt", List.of("UPDATE", "DELETE"));
        withheld.put("settlement_approval", List.of("UPDATE", "DELETE"));
        withheld.put("payable_export", List.of("UPDATE", "DELETE"));
        // V66: a withholding is written with its document; only its certificate is updated (ADR-027).
        withheld.put("carrier_invoice_withholding", List.of("DELETE"));
        // A measurement is superseded, not corrected; the feed is trimmed, so DELETE stays (V29).
        withheld.put("tracking_position", List.of("UPDATE"));
        // Corrected in place, never removed (V28, V32, V34, V35, V40, V41, V45).
        withheld.put("order_delivery", List.of("DELETE"));
        withheld.put("order_delivery_line", List.of("DELETE"));
        withheld.put("notification", List.of("DELETE"));
        withheld.put("company_settings", List.of("DELETE"));
        withheld.put("webhook_delivery", List.of("DELETE"));
        withheld.put("tender_waterfall", List.of("DELETE"));
        withheld.put("tender_waterfall_candidate", List.of("DELETE"));
        withheld.put("appointment", List.of("DELETE"));
        // V53: a received document is a record of a fact; UPDATE only to supersede it.
        withheld.put("external_dispatch", List.of("DELETE"));
        withheld.put("external_dispatch_order", List.of("UPDATE", "DELETE"));
        withheld.put("warehouse_milestone", List.of("UPDATE", "DELETE"));
        // A hold is lifted with a reason, never erased (V54).
        withheld.put("order_hold", List.of("DELETE"));
        // V74: a tracking link is revoked, never erased; UPDATE is granted on the revocation and view columns only, so the
        // table-level privilege is absent (column grants are not table grants).
        withheld.put("tracking_link", List.of("UPDATE", "DELETE"));
        // V77: the AI usage ledger is append-only - a metered call is never edited or erased.
        withheld.put("ai_usage", List.of("UPDATE", "DELETE"));
        // V84: a company's fitted model is replaced by the next fit, never deleted.
        withheld.put("delay_risk_model", List.of("DELETE"));
        // V55: a document is replaced, never deleted; its order links are rewritten whole.
        withheld.put("logistics_document", List.of("DELETE"));
        withheld.put("logistics_document_order", List.of("UPDATE"));
        // V69: a guide's recipients are rewritten whole on a re-send, like its order links.
        withheld.put("logistics_document_recipient", List.of("UPDATE"));
        // V57: a tracked document is reported and returned, never removed; its history and
        // evidence are append-only.
        withheld.put("document_delivery", List.of("DELETE"));
        withheld.put("document_delivery_order", List.of("UPDATE", "DELETE"));
        withheld.put("document_delivery_event", List.of("UPDATE", "DELETE"));
        withheld.put("portal_action_receipt", List.of("UPDATE", "DELETE"));
        // V82: a chat message is written once (only its read marker is updatable, a column grant); a load
        // check and its lines are records; a location proposal is reviewed, never deleted.
        withheld.put("trip_message", List.of("UPDATE", "DELETE"));
        withheld.put("trip_load_check", List.of("UPDATE", "DELETE"));
        withheld.put("trip_load_check_line", List.of("UPDATE", "DELETE"));
        withheld.put("location_position_proposal", List.of("DELETE"));
        withheld.put("document_delivery_evidence", List.of("UPDATE", "DELETE"));
        // V59: a profile the warehouse stops sending stays as the last known copy.
        withheld.put("material_profile", List.of("DELETE"));
        // V61: records of facts, written once.
        withheld.put("business_outbox_event", List.of("UPDATE", "DELETE"));
        withheld.put("warehouse_order_event", List.of("UPDATE", "DELETE"));
        // V72: a fleet document is deactivated, never deleted; a policy and the window are edited in place.
        withheld.put("fleet_document", List.of("DELETE"));
        withheld.put("fleet_document_policy", List.of("DELETE"));
        withheld.put("fleet_compliance_settings", List.of("DELETE"));
        // V80: a policy is switched off, a message is history, a contact is edited; a survey is the
        // customer's word and is never changed.
        withheld.put("customer_notification_policy", List.of("DELETE"));
        withheld.put("order_notification_contact", List.of("DELETE"));
        withheld.put("customer_notification", List.of("DELETE"));
        withheld.put("delivery_survey", List.of("UPDATE", "DELETE"));
        // V88: a phone is revoked, never deleted; a push is history; an incident video is append-only.
        withheld.put("push_device", List.of("DELETE"));
        withheld.put("driver_push", List.of("DELETE"));
        withheld.put("trip_exception_evidence", List.of("UPDATE", "DELETE"));
        // V87: a connector is switched off, never deleted; its events are processed and retried in place.
        withheld.put("order_connector", List.of("DELETE"));
        withheld.put("order_connector_event", List.of("DELETE"));
        // V86: a widget is switched off, never deleted; a lockout row is reset by the next success.
        withheld.put("tracking_widget", List.of("DELETE"));
        withheld.put("tracking_widget_lockout", List.of("DELETE"));
        // V93: a collection is append-only (a mistake is an ADJUSTMENT row); a hand-over is decided, never
        // deleted. An order's COD terms are replaced or removed with the order's own keying: full grant.
        withheld.put("cod_collection", List.of("UPDATE", "DELETE"));
        withheld.put("cod_handover", List.of("DELETE"));
        withheld.put("order_type", List.of("DELETE"));
        withheld.put("origin_shipment_numbering", List.of("DELETE"));
        // V95: the reschedule history is append-only (ADR-043).
        withheld.put("order_reschedule", List.of("UPDATE", "DELETE"));
        // V97: what a driver proposed never changes; only the decision columns are granted (ADR-045).
        withheld.put("stop_sequence_proposal", List.of("UPDATE", "DELETE"));
        // V98: a collection task is cancelled, never deleted (ADR-046).
        withheld.put("collection_task", List.of("DELETE"));
        // Canonical location replaced these; they are read-only projections now (V23).
        withheld.put("origin", List.of("INSERT", "UPDATE", "DELETE"));
        withheld.put("destination", List.of("INSERT", "UPDATE", "DELETE"));
        // The authorization catalogue: Flyway reference data, read-only to the application (V50).
        // Their policy is p_backend_managed USING (true), so the grant is the only control here.
        withheld.put("role", List.of("INSERT", "UPDATE", "DELETE"));
        withheld.put("permission", List.of("INSERT", "UPDATE", "DELETE"));
        withheld.put("role_permission", List.of("INSERT", "UPDATE", "DELETE"));

        for (var entry : withheld.entrySet()) {
            String table = entry.getKey();
            assertThat(APPLICATION_TABLES)
                    .as("tms.%s is expected to be an application table", table)
                    .contains(table);
            assertThat(bool("SELECT has_table_privilege('tms_app', 'tms." + table + "', 'SELECT')"))
                    .as("tms_app must still be able to read tms.%s", table)
                    .isTrue();
            for (String verb : entry.getValue()) {
                assertThat(bool("SELECT has_table_privilege('tms_app', 'tms." + table + "', '" + verb + "')"))
                        .as("tms_app must not hold %s on tms.%s. A GRANT that omits the verb does "
                                + "not withhold it - V13's ALTER DEFAULT PRIVILEGES granted all "
                                + "four at CREATE TABLE time - so the migration needs an explicit "
                                + "REVOKE %s ON tms.%s FROM tms_app (V50)", verb, table, verb, table)
                        .isFalse();
            }
        }
    }

    @Test
    @DisplayName("PUBLIC holds no privilege on the schema, its tables or its functions")
    void publicHasNothing() throws SQLException {
        assertThat(bool("SELECT has_schema_privilege('public', 'tms', 'USAGE')")).isFalse();
        assertThat(bool("SELECT has_function_privilege('public', 'tms.set_updated_at()', 'EXECUTE')")).isFalse();
        for (String table : APPLICATION_TABLES) {
            assertThat(bool("SELECT has_table_privilege('public', 'tms." + table + "', 'SELECT')"))
                    .as("PUBLIC must not be able to read tms.%s", table)
                    .isFalse();
        }
    }

    @Test
    @DisplayName("Supabase API roles cannot reach the schema even if the platform creates them")
    void supabaseApiRolesAreDenied() throws SQLException {
        execute("CREATE ROLE anon NOLOGIN");
        execute("CREATE ROLE authenticated NOLOGIN");

        for (String apiRole : List.of("anon", "authenticated")) {
            assertThat(bool("SELECT has_schema_privilege('" + apiRole + "', 'tms', 'USAGE')"))
                    .as("%s must not have USAGE on schema tms", apiRole)
                    .isFalse();
            assertThat(bool("SELECT has_table_privilege('" + apiRole + "', 'tms.organization', 'SELECT')"))
                    .as("%s must not be able to read tenant data", apiRole)
                    .isFalse();
        }

        // And it is a real refusal at query time, not only a catalogue statement.
        execute("SET LOCAL ROLE anon");
        Throwable denied = catchThrowable(() -> execute("SELECT id FROM tms.organization"));
        assertThat(denied).isInstanceOf(SQLException.class);
        assertThat(((SQLException) denied).getSQLState()).isEqualTo(INSUFFICIENT_PRIVILEGE);
    }

    @Test
    @DisplayName("application tables live outside public, where the Supabase Data API looks")
    void nothingIsPublishedInThePublicSchema() throws SQLException {
        assertThat(strings("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = 'public' AND table_type = 'BASE TABLE'
                  AND table_name IN ('app_user','organization','company','role','permission',
                                     'role_permission','membership','membership_role',
                                     'origin','zone','destination','frequency',
                                     'frequency_weekly_rule','frequency_exception',
                                     'route','route_stop','carrier','vehicle_type','vehicle',
                                     'transport_order','transport_order_line')
                ORDER BY 1
                """)).isEmpty();
    }

    // --- helpers -----------------------------------------------------------------

    private List<String> strings(String sql) throws SQLException {
        List<String> values = new ArrayList<>();
        try (Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery(sql)) {
            while (resultSet.next()) {
                values.add(resultSet.getString(1));
            }
        }
        return values;
    }

    private boolean bool(String sql) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getBoolean(1);
        }
    }

    private void execute(String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }
}
