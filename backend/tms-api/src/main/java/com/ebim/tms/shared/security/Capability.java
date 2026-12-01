package com.ebim.tms.shared.security;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Module-level capability names, used by the UI to decide which sections and actions to show.
 *
 * <p>These are the coarse names the product speaks in ({@code MASTER_DATA_VIEW},
 * {@code TRIPS_MANAGE}, ...). Each one is a group of {@link Permission}s and is
 * <em>derived</em> from them - it is never stored, never granted and never enforced.
 *
 * <p><b>Enforcement uses {@link Permission}, always.</b> A capability answers "should this menu
 * entry be visible", which is a UX question; the endpoint behind the menu entry still checks
 * its own fine-grained permission server-side, so hiding or un-hiding a button changes
 * nothing about what a caller may actually do.
 *
 * <p>A capability is held when the caller holds <em>at least one</em> of its permissions,
 * because it gates entry to a screen that will then enforce its own rules per resource.
 */
public enum Capability {

    MASTER_DATA_VIEW(
            Permission.MASTERDATA_LOCATION_READ,
            Permission.MASTERDATA_ORIGIN_READ,
            Permission.MASTERDATA_ZONE_READ,
            Permission.MASTERDATA_DESTINATION_READ,
            Permission.MASTERDATA_FREQUENCY_READ,
            Permission.MASTERDATA_ROUTE_READ,
            Permission.MASTERDATA_MATERIAL_PROFILE_READ),
    MASTER_DATA_MANAGE(
            Permission.MASTERDATA_LOCATION_MANAGE,
            Permission.MASTERDATA_ORIGIN_MANAGE,
            Permission.MASTERDATA_ZONE_MANAGE,
            Permission.MASTERDATA_DESTINATION_MANAGE,
            Permission.MASTERDATA_FREQUENCY_MANAGE,
            Permission.MASTERDATA_ROUTE_MANAGE),

    FLEET_VIEW(
            Permission.FLEET_CARRIER_READ,
            Permission.FLEET_VEHICLE_TYPE_READ,
            Permission.FLEET_VEHICLE_READ,
            Permission.FLEET_DRIVER_READ,
            // V72: the compliance documents screen lives in the fleet menu.
            Permission.FLEET_DOCUMENT_READ),
    FLEET_MANAGE(
            Permission.FLEET_CARRIER_MANAGE,
            Permission.FLEET_VEHICLE_TYPE_MANAGE,
            Permission.FLEET_VEHICLE_MANAGE,
            Permission.FLEET_DRIVER_MANAGE,
            Permission.FLEET_DOCUMENT_MANAGE,
            Permission.FLEET_DOCUMENT_POLICY_MANAGE),

    ORDERS_VIEW(Permission.ORDERS_ORDER_READ),
    ORDERS_MANAGE(Permission.ORDERS_ORDER_MANAGE, Permission.ORDERS_HOLD_MANAGE, Permission.ORDERS_TRACKING_LINK_MANAGE),

    PLANNING_VIEW(Permission.PLANNING_PLAN_READ),
    PLANNING_MANAGE(Permission.PLANNING_PLAN_MANAGE),

    /**
     * Tendering joins the trips group rather than getting a capability of its own (migration V31):
     * it has no screen of its own, it is a card on the trip workspace, and a role that may answer
     * tenders needs that screen. The finer question - may this account see the offered price -
     * stays where it is enforced, on {@code planning.tender:read}.
     */
    TRIPS_VIEW(Permission.PLANNING_TRIP_READ, Permission.PLANNING_TENDER_READ),
    TRIPS_MANAGE(
            Permission.PLANNING_TRIP_MANAGE,
            // Operating a trip (V25) and tendering it (V31) are separate authorities and stay
            // separate where they are enforced. They share this capability because they share a
            // screen: all three open the trip workspace, and a capability answers "should this menu
            // entry be visible", never "may this caller do it".
            Permission.PLANNING_TRIP_EXECUTE,
            // V52: dispatching past the warehouse is done from the same trip workspace.
            Permission.PLANNING_TRIP_DISPATCH_OVERRIDE,
            Permission.PLANNING_TENDER_MANAGE),

    TRANSPORT_MONITOR_VIEW(Permission.MONITORING_TRANSPORT_READ),

    /**
     * The carrier scorecard ({@code docs/domain/CARRIER_SCORECARD_V1.md}). Backed by the same
     * permission as the transport monitor - the endpoint enforces {@code monitoring.transport:read},
     * because this is the transport the control tower shows by carrier, asked over a range - and a
     * capability of its own so the menu entry is a name the product can grant, hide or document on
     * its own. No migration: a capability is derived from permissions and never stored.
     */
    CARRIER_SCORECARD_VIEW(Permission.MONITORING_TRANSPORT_READ),

    /**
     * The driver scorecard (ADR-041 section 2): the carrier scorecard's sibling per driver, behind the
     * same permission for the same reason. Its cash-on-delivery column needs {@code settlement.invoice:read}
     * as well and is answered null without it.
     */
    DRIVER_SCORECARD_VIEW(Permission.MONITORING_TRANSPORT_READ),

    /** The document delivery monitor (ADR-018). */
    DOCUMENT_DELIVERY_VIEW(Permission.PLANNING_DOCUMENT_DELIVERY_READ),
    DOCUMENT_DELIVERY_MANAGE(Permission.PLANNING_DOCUMENT_DELIVERY_RETURN),

    /** The carrier portal (ADR-018): the only capability a carrier user holds. */
    CARRIER_PORTAL(Permission.PORTAL_TRIP_READ, Permission.PORTAL_DOCUMENT_REPORT, Permission.PORTAL_STOP_EXECUTE,
            Permission.PORTAL_DELIVERY_REPORT),

    /** "Mis facturas" in the carrier portal (V67, ADR-023 section 2). */
    CARRIER_INVOICES(Permission.PORTAL_INVOICE_READ),

    /**
     * The dock board (migration V41).
     *
     * <p>Its own capability rather than folded into trips: the people who read it are the yard, the
     * gate and the warehouse, and none of them plans shipments. A viewer holds the read for the
     * same reason - a booking carries no price, unlike a tender.
     */
    APPOINTMENTS_VIEW(Permission.APPOINTMENTS_APPOINTMENT_READ),
    APPOINTMENTS_MANAGE(
            Permission.APPOINTMENTS_APPOINTMENT_MANAGE,
            // Configuring a door and booking one are separate authorities and stay separate where
            // they are enforced. They share this capability because they share a screen, which is
            // the question a capability answers.
            Permission.APPOINTMENTS_RESOURCE_MANAGE),

    /**
     * Tariffs and what a shipment cost (migration V30). One capability over both resources: they
     * share a screen group, and the finer question - may this account see the <em>agreement</em>
     * as well as the figure - stays where it is enforced, on the two permissions.
     */
    RATES_VIEW(Permission.RATES_RATE_CARD_READ, Permission.RATES_TRIP_COST_READ),
    RATES_MANAGE(Permission.RATES_RATE_CARD_MANAGE, Permission.RATES_TRIP_COST_MANAGE),

    /**
     * Freight audit (migration V46). Its own capability rather than folded into rates: the people
     * who audit invoices are finance, and the people who maintain tariffs are commercial.
     *
     * <p>{@code SETTLEMENT_MANAGE} deliberately carries matching but <b>not</b> approval or export.
     * Deciding an expenditure is payable, and handing it to accounting, are separate authorities
     * from working the audit queue - and an account that can do the first two by holding the third
     * would let whoever keys an invoice approve their own.
     */
    SETTLEMENT_VIEW(Permission.SETTLEMENT_INVOICE_READ),
    SETTLEMENT_MANAGE(
            Permission.SETTLEMENT_INVOICE_MANAGE,
            Permission.SETTLEMENT_INVOICE_MATCH,
            Permission.SETTLEMENT_TOLERANCE_MANAGE),
    SETTLEMENT_APPROVE(Permission.SETTLEMENT_INVOICE_APPROVE),
    SETTLEMENT_EXPORT(Permission.SETTLEMENT_INVOICE_EXPORT),

    /**
     * Freight accruals (migration V65, ADR-023). Apart from the invoice capabilities: reading the
     * open obligation, handing its journal to accounting and reversing it are three authorities.
     */
    ACCRUAL_VIEW(Permission.SETTLEMENT_ACCRUAL_READ),
    ACCRUAL_EXPORT(Permission.SETTLEMENT_ACCRUAL_EXPORT),
    ACCRUAL_MANAGE(Permission.SETTLEMENT_ACCRUAL_MANAGE),

    /** Cost to serve (migration V68, ADR-026): the report, and recalculating a trip's allocation. */
    COST_TO_SERVE_VIEW(Permission.SETTLEMENT_COST_ALLOCATION_READ),
    COST_ALLOCATION_MANAGE(Permission.SETTLEMENT_COST_ALLOCATION_MANAGE),

    /**
     * Freight claims and the incident centre (migration V71): reading them, opening and working
     * one, and deciding it - the last of which is four-eyes against whoever opened the claim.
     */
    CLAIMS_VIEW(Permission.SETTLEMENT_CLAIM_READ),
    CLAIMS_MANAGE(Permission.SETTLEMENT_CLAIM_MANAGE),
    CLAIMS_DECIDE(Permission.SETTLEMENT_CLAIM_DECIDE),

    /**
     * The carbon footprint (migration V73). Its own capability rather than folded into cost to
     * serve: a sustainability officer reads emissions and has no business reading what each
     * customer costs.
     */
    EMISSIONS_VIEW(Permission.SETTLEMENT_EMISSION_READ),

    /**
     * The company's fiscal regime (migration V66, ADR-027): editing its fiscal country, VAT rates and
     * withholdings. Reading the resolved regime uses {@link #SETTLEMENT_VIEW}.
     */
    TAX_REGIME_MANAGE(Permission.SETTLEMENT_TAX_MANAGE),

    /**
     * Payment status (migration V67, ADR-023 section 2): keying a payment, scheduling and holding are
     * one authority; confirming somebody else's payment is another. Reading uses {@link #SETTLEMENT_VIEW}.
     */
    PAYMENT_RECORD(Permission.SETTLEMENT_PAYMENT_RECORD),
    PAYMENT_CONFIRM(Permission.SETTLEMENT_PAYMENT_CONFIRM),

    /**
     * «Cobranza en ruta» (V93, ADR-041): reading expected against collected, recording a payment, a
     * correction or the driver's cash hand-over, and confirming somebody else's count. No permission of
     * its own: the same finance authorities that read invoices and record and confirm payments (four eyes).
     */
    CASH_ON_DELIVERY_VIEW(Permission.SETTLEMENT_INVOICE_READ),
    CASH_ON_DELIVERY_RECORD(Permission.SETTLEMENT_PAYMENT_RECORD),
    CASH_ON_DELIVERY_CONFIRM(Permission.SETTLEMENT_PAYMENT_CONFIRM),

    /**
     * Resource scheduling (migration V47). Its own capability rather than folded into the fleet
     * masters: maintaining a truck's record and planning its day are different jobs, done by
     * different people, on different screens.
     */
    WORK_ASSIGNMENT_VIEW(Permission.FLEET_WORK_ASSIGNMENT_READ),
    WORK_ASSIGNMENT_MANAGE(Permission.FLEET_WORK_ASSIGNMENT_MANAGE),

    /**
     * What our own trucks cost to run (migration V48).
     *
     * <p>Deliberately NOT folded into {@code RATES_*}. A tariff is a commercial agreement with a
     * carrier; this is a finance model of our own operation, and gating the screen on RATES_VIEW
     * would hide it from a planner who is allowed to see the cost and not the tariffs - which is
     * exactly the pairing an installation is most likely to want.
     */
    OWN_FLEET_COSTING_VIEW(Permission.COSTING_OWN_FLEET_READ),
    OWN_FLEET_COSTING_MANAGE(Permission.COSTING_OWN_FLEET_WRITE),

    /**
     * Deliberately separate from {@code IAM_*}: issuing a machine credential is not the same
     * decision as inviting a person, and an installation may well want the two in different hands.
     *
     * <p>Webhook subscriptions (migration V35) join it rather than getting a capability of their
     * own, because they share the screen: the Integration Hub answers "what is connected to us"
     * with inbound credentials on one tab and outbound endpoints on the other. The finer question -
     * may this account configure where our data is <em>sent</em>, as opposed to who may write into
     * us - stays where it is enforced, on the two {@code integration.webhook:*} permissions, and
     * the tab a caller cannot read simply does not appear.
     */
    INTEGRATION_VIEW(Permission.INTEGRATION_CLIENT_READ, Permission.INTEGRATION_WEBHOOK_READ),
    INTEGRATION_MANAGE(Permission.INTEGRATION_CLIENT_MANAGE, Permission.INTEGRATION_WEBHOOK_MANAGE),

    IAM_VIEW(
            Permission.IAM_ORGANIZATION_READ,
            Permission.IAM_COMPANY_READ,
            Permission.IAM_USER_READ,
            Permission.IAM_MEMBERSHIP_READ),
    IAM_MANAGE(
            Permission.IAM_ORGANIZATION_MANAGE,
            Permission.IAM_COMPANY_MANAGE,
            Permission.IAM_USER_MANAGE,
            Permission.IAM_MEMBERSHIP_MANAGE),

    // V80, ADR-032: «Avisos al cliente» and «Avisos enviados».
    CUSTOMER_NOTIFICATIONS_VIEW(Permission.NOTIFICATION_CUSTOMER_MESSAGE_READ,
            Permission.NOTIFICATION_CUSTOMER_POLICY_MANAGE),
    CUSTOMER_NOTIFICATIONS_MANAGE(Permission.NOTIFICATION_CUSTOMER_POLICY_MANAGE),

    AUDIT_VIEW(Permission.AUDIT_LOG_READ),

    /** AI assistance (migration V77, ADR-035): the copilot panels, and the company's AI switch. */
    AI_COPILOT_VIEW(Permission.INTELLIGENCE_COPILOT_READ),
    AI_SETTINGS_MANAGE(Permission.INTELLIGENCE_SETTINGS_MANAGE);

    private final Set<Permission> permissions;

    Capability(Permission... permissions) {
        this.permissions = Set.of(permissions);
    }

    public Set<Permission> permissions() {
        return permissions;
    }

    public boolean isHeldWith(Set<Permission> held) {
        return permissions.stream().anyMatch(held::contains);
    }

    /** The capabilities implied by a permission set, in declaration order. */
    public static List<Capability> from(Set<Permission> held) {
        if (held.isEmpty()) {
            return List.of();
        }
        return Arrays.stream(values()).filter(capability -> capability.isHeldWith(held)).toList();
    }

    /** Every permission reachable through a capability; used to prove the mapping is complete. */
    static Set<Permission> allMapped() {
        EnumSet<Permission> mapped = EnumSet.noneOf(Permission.class);
        Arrays.stream(values()).forEach(capability -> mapped.addAll(capability.permissions()));
        return mapped;
    }
}
