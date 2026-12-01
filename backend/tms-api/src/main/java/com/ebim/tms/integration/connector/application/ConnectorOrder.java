package com.ebim.tms.integration.connector.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * One order as any platform describes it, after its mapper and before TMS rules apply (ADR-038).
 *
 * <p>The three mappers ({@link ShopifyOrderMapper}, {@link WooCommerceOrderMapper},
 * {@link OdooPickingMapper}) only translate field names and units; every decision - which status
 * creates, which cancels, where the order ships from, what the service date is - is taken once, in
 * {@link OrderConnectorIntakeService}, from the connector's configuration.
 *
 * @param cancelled     the platform said so outright (Shopify {@code orders/cancelled} or a
 *                      {@code cancelled_at}, WooCommerce {@code order.deleted}); a status listed in the
 *                      connector's cancel statuses is a cancellation too
 * @param status        the platform's own status value, lower case, matched against the mapping
 * @param requestedDate an explicit delivery date the order carries, or null
 */
public record ConnectorOrder(
        String externalId,
        String externalNumber,
        boolean cancelled,
        String status,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        LocalDate requestedDate,
        String customerName,
        String phone,
        String email,
        Address shipTo,
        List<Line> lines,
        BigDecimal totalWeightKg,
        String note) {

    public ConnectorOrder {
        lines = lines == null ? List.of() : List.copyOf(lines);
    }

    /** Where it goes. Coordinates only when the platform has them (Shopify, Odoo with geolocation). */
    public record Address(
            String name,
            String address1,
            String address2,
            String city,
            String province,
            String zip,
            String countryCode,
            BigDecimal latitude,
            BigDecimal longitude) {

        public boolean isEmpty() {
            return blank(address1) && blank(city) && blank(province);
        }

        private static boolean blank(String value) {
            return value == null || value.isBlank();
        }
    }

    /**
     * One product line. {@code sku} becomes the TMS material code, so a warehouse material profile with
     * that code is copied onto the line (ADR-022); {@code unitWeightKg} is what the platform knows.
     */
    public record Line(String sku, String description, BigDecimal quantity, String uom, BigDecimal unitWeightKg,
            BigDecimal unitVolumeM3) {
    }
}
