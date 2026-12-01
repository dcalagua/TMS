package com.ebim.tms.integration.connector.domain;

import java.util.Locale;

/**
 * The platforms an order connector speaks (V87/V92 {@code ck_order_connector_type}, ADR-038).
 *
 * <p>Two shapes. Shopify, WooCommerce, Jumpseller and Tiendanube <b>push</b>: the shop calls a webhook URL
 * that TMS hands out, and signs each delivery with a secret both sides know. Odoo and SAP Business One are
 * <b>pulled</b>: TMS calls their API on a schedule with the connector's credential. The defaults below are
 * what a new connector of each type starts with; the administrator may change them.
 */
public enum OrderConnectorType {

    /** {@code financial_status} values that create or update; cancellation is its own topic. */
    SHOPIFY("SHOPIFY", "SH", "paid,partially_paid,authorized", "", true),

    /** Order {@code status} values. {@code processing} is "paid, to be shipped" in WooCommerce. */
    WOOCOMMERCE("WOO", "WC", "processing", "cancelled,refunded,failed", true),

    /** {@code stock.picking} {@code state} values of outgoing deliveries. */
    ODOO("ODOO", "OD", "assigned,confirmed", "cancel", false),

    /** Order {@code status}, normalised ({@code "Pending Payment"} -> {@code pending_payment}). V92. */
    JUMPSELLER("JUMPSELLER", "JS", "paid", "canceled", true),

    /** Order {@code payment_status}; a cancelled order ({@code status}, the topic) is its own signal. V92. */
    TIENDANUBE("TIENDANUBE", "TN", "paid,authorized", "", true),

    /** The document state TMS derives from Service Layer: {@code open}, {@code closed}, {@code cancelled}. V92. */
    SAP_B1("SAPB1", "B1", "open", "cancelled", false);

    private final String sourcePrefix;
    private final String destinationPrefix;
    private final String defaultAcceptStatuses;
    private final String defaultCancelStatuses;
    private final boolean webhook;

    OrderConnectorType(String sourcePrefix, String destinationPrefix, String defaultAcceptStatuses,
            String defaultCancelStatuses, boolean webhook) {
        this.sourcePrefix = sourcePrefix;
        this.destinationPrefix = destinationPrefix;
        this.defaultAcceptStatuses = defaultAcceptStatuses;
        this.defaultCancelStatuses = defaultCancelStatuses;
        this.webhook = webhook;
    }

    /** The first half of {@code external_source}: {@code SHOPIFY-1A2B3C4D}. */
    public String sourcePrefix() {
        return sourcePrefix;
    }

    /** The first half of an auto-created destination's code: {@code SH-0F3A9C12D4E5}. */
    public String destinationPrefix() {
        return destinationPrefix;
    }

    public String defaultAcceptStatuses() {
        return defaultAcceptStatuses;
    }

    public String defaultCancelStatuses() {
        return defaultCancelStatuses;
    }

    /** Whether the platform pushes signed webhooks (true) or TMS pulls (false). */
    public boolean isWebhook() {
        return webhook;
    }

    /** The last path segment of the webhook URL: {@code /integration/v1/connectors/{id}/shopify}. */
    public String webhookSegment() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** What a person calls the platform: in the credential's name, a hold's reason, a log line. */
    public String label() {
        return switch (this) {
            case SHOPIFY -> "Shopify";
            case WOOCOMMERCE -> "WooCommerce";
            case ODOO -> "Odoo";
            case JUMPSELLER -> "Jumpseller";
            case TIENDANUBE -> "Tiendanube";
            case SAP_B1 -> "SAP Business One";
        };
    }
}
