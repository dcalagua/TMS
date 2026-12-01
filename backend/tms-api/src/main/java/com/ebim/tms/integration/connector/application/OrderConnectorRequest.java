package com.ebim.tms.integration.connector.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * Creates or edits an order connector (ADR-038, V87/V92).
 *
 * <p>{@code secret} is write-only: the Shopify app's client secret, the WooCommerce webhook secret, the
 * Jumpseller hooks token, the Tiendanube app secret, the Odoo API key or the SAP Business One password. Sent,
 * it replaces the stored one; omitted or blank on an edit, the stored one stays. {@code apiToken} (Tiendanube's
 * REST access token) follows the same rule. Neither ever comes back - views carry a four-character hint.
 *
 * @param type          {@code SHOPIFY}, {@code WOOCOMMERCE}, {@code ODOO}, {@code JUMPSELLER}, {@code TIENDANUBE}
 *                      or {@code SAP_B1}; ignored on an edit (fixed)
 * @param storeId       Tiendanube: the store id ({@code user_id} of the app installation)
 * @param sapb1Document SAP B1: {@code ORDERS} (default) or {@code DELIVERY_NOTES}
 * @param sapb1WriteBackField SAP B1: a user-defined field {@code U_xxx} for the tracking link; blank = Comments
 * @param sapb1TlsSha256 SAP B1: the SHA-256 of the Service Layer certificate to trust (hex, colons allowed)
 * @param version       the connector's version on an edit, for optimistic locking; null on a create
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
        Long version,
        @Size(max = 20) String storeId,
        @Size(max = 500) String apiToken,
        @Size(max = 300) String sapb1BaseUrl,
        @Size(max = 120) String sapb1CompanyDb,
        @Size(max = 200) String sapb1Username,
        @Size(max = 20) String sapb1Document,
        Boolean sapb1WriteBack,
        @Size(max = 60) String sapb1WriteBackField,
        @Size(max = 100) String sapb1TlsSha256) {

    /**
     * Never prints {@code secret} or {@code apiToken} (security review 2026-11-30): Spring MVC logs the bound body
     * at DEBUG, and a record's own {@code toString} would put the key in that line.
     */
    @Override
    public String toString() {
        return "OrderConnectorRequest[type=" + type + ", name=" + name + ", originId=" + originId
                + ", odooBaseUrl=" + odooBaseUrl + ", odooDatabase=" + odooDatabase + ", storeId=" + storeId
                + ", sapb1BaseUrl=" + sapb1BaseUrl + ", sapb1CompanyDb=" + sapb1CompanyDb + ", enabled=" + enabled
                + ", version=" + version + ", secret=" + (secret == null || secret.isBlank() ? "<unset>" : "<set>")
                + ", apiToken=" + (apiToken == null || apiToken.isBlank() ? "<unset>" : "<set>") + "]";
    }
}
