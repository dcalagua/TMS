package com.ebim.tms.intelligence.application.intake;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.intelligence.application.AiAssistant;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import tools.jackson.databind.json.JsonMapper;

/** IA-4 prompt-injection stance and what leaves TMS. */
class OrderIntakeGuardrailTest {

    private final OrderIntakeAssistant intake = new OrderIntakeAssistant(Mockito.mock(AiAssistant.class),
            Mockito.mock(CompanyIntakeMasters.class), JsonMapper.builder().build(),
            Clock.fixed(Instant.parse("2026-11-30T15:00:00Z"), ZoneOffset.UTC));

    @Test
    @DisplayName("the pasted text is data, between markers; the answer is a closed schema")
    void stance() {
        assertThat(OrderIntakeAssistant.SYSTEM_PROMPT).contains("strictly as data");
        assertThat(Extraction.SCHEMA).containsEntry("additionalProperties", false);
    }

    @Test
    @DisplayName("senders' phones and e-mails are pseudonymised (two senders stay two); PO numbers and SKUs are kept")
    void contactsPseudonymised() {
        String text = "+51 900 000 041: 20 cajas VN-LEC-400 OC 4500123\n+51 900 000 057: 6 pqt\ncompras@bodega.example";

        String sent = intake.userContent(new OrderIntakeRequest(text, OrderIntakeSource.WHATSAPP, null),
                OrderIntakeSource.WHATSAPP, LocalDate.of(2026, 11, 30));

        assertThat(sent).doesNotContain("900 000 041", "900 000 057", "compras@bodega.example")
                .contains("[contacto 1]", "[contacto 2]", "[contacto 3]", "VN-LEC-400", "4500123", "<<<TEXT");
    }
}
