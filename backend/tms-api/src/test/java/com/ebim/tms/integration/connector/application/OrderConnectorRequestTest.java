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
                "odoo-api-key-1234567890", true, null);

        assertThat(request.toString()).doesNotContain("odoo-api-key-1234567890").contains("secret=<set>");
    }
}
