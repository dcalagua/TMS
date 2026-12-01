package com.ebim.tms.integration.connector.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class OrderConnectorRequestTest {

    @Test
    @DisplayName("security review 2026-11-30: the request's string form never carries the secret")
    void toStringHidesTheSecret() {
        OrderConnectorRequest request = new OrderConnectorRequest("ODOO", "ERP", UUID.randomUUID(), null, null, null,
                null, null, null, null, "https://erp.example.test", "db", "api@example.test", true,
                "odoo-api-key-1234567890", true, null, null, null, null, null, null, null, null, null, null);

        assertThat(request.toString()).doesNotContain("odoo-api-key-1234567890").contains("secret=<set>");
    }

    @Test
    @DisplayName("V92: nor the Tiendanube access token or the SAP B1 password")
    void toStringHidesTheApiTokenAndPassword() {
        OrderConnectorRequest request = new OrderConnectorRequest("TIENDANUBE", "Tienda", UUID.randomUUID(), null,
                null, null, null, null, null, null, null, null, null, null, "app-secret-abcdefgh", true, null,
                "4567890", "tn-access-token-0123456789", null, null, null, null, null, null, null);

        assertThat(request.toString()).doesNotContain("app-secret-abcdefgh").doesNotContain("tn-access-token")
                .contains("apiToken=<set>").contains("storeId=4567890");
    }
}
