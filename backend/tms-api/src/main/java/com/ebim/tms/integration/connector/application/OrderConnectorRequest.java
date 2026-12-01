package com.ebim.tms.integration.connector.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * Creates or edits an order connector (ADR-038).
 *
 * <p>{@code secret} is write-only: the Shopify app's client secret, the WooCommerce webhook secret or the
 * Odoo API key. Sent, it replaces the stored one; omitted or blank on an edit, the stored one stays. It
 * never comes back - views carry a four-character hint.
 *
 * @param type        {@code SHOPIFY}, {@code WOOCOMMERCE} or {@code ODOO}; ignored on an edit (fixed)
 * @param version     the connector's version on an edit, for optimistic locking; null on a create
 */
public record OrderConnectorRequest(
        String type,
        @NotBlank @Size(max = 120) String name,
        @NotNull UUID originId,
        @Size(max = 20) String defaultPriority,
        @Min(0) @Max(30) Integer serviceDateOffsetDays,
        Boolean markReadyForPlanning,
        @Size(max = 2) String defaultCountry,
        Boolean geocodeDestinations,
        @Size(max = 300) String acceptStatuses,
        @Size(max = 300) String cancelStatuses,
        @Size(max = 300) String odooBaseUrl,
        @Size(max = 120) String odooDatabase,
        @Size(max = 200) String odooUsername,
        Boolean odooWriteBack,
        @Size(max = 500) String secret,
        Boolean enabled,
        Long version) {

    /**
     * Never prints {@code secret} (security review 2026-11-30): Spring MVC logs the bound body at DEBUG, and a
     * record's own {@code toString} would put the API key in that line.
     */
    @Override
    public String toString() {
        return "OrderConnectorRequest[type=" + type + ", name=" + name + ", originId=" + originId
                + ", odooBaseUrl=" + odooBaseUrl + ", odooDatabase=" + odooDatabase + ", enabled=" + enabled
                + ", version=" + version + ", secret=" + (secret == null || secret.isBlank() ? "<unset>" : "<set>")
                + "]";
    }
}
