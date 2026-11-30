package com.ebim.tms.notification.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.shared.notification.CustomerNoticeType;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CustomerMessageTemplatesTest {

    @Test
    @DisplayName("every built-in Spanish template is valid, short and uses only known placeholders")
    void builtInTemplatesAreValid() {
        for (CustomerNoticeType type : CustomerNoticeType.values()) {
            String body = CustomerMessageTemplates.defaultBody(type);
            assertThat(body).as(type.name()).isNotBlank();
            assertThat(body.length()).as(type.name()).isLessThanOrEqualTo(CustomerMessageTemplates.MAX_BODY_LENGTH);
            assertThat(CustomerMessageTemplates.unknownPlaceholders(body)).as(type.name()).isEmpty();
            assertThat(CustomerMessageTemplates.placeholdersIn(body)).as(type.name()).contains("pedido");
        }
        // The survey invitation travels with the delivered message.
        assertThat(CustomerMessageTemplates.defaultBody(CustomerNoticeType.DELIVERED)).contains("{{enlace}}");
    }

    @Test
    @DisplayName("placeholders render, tolerate spaces and case, and a typo is reported instead of rendered")
    void rendersAndValidates() {
        Map<String, String> values = Map.of("cliente", "María", "pedido", "TO-1", "eta", "hoy entre las 14:00 y las 15:00");
        assertThat(CustomerMessageTemplates.render("Hola {{ cliente }}, tu pedido {{PEDIDO}} llega {{eta}}.", values))
                .isEqualTo("Hola María, tu pedido TO-1 llega hoy entre las 14:00 y las 15:00.");
        assertThat(CustomerMessageTemplates.unknownPlaceholders("Hola {{clienet}} {{pedido}} {{precio}}"))
                .containsExactly("clienet", "precio");
        assertThat(CustomerMessageTemplates.placeholdersIn("{{pedido}} {{cliente}} {{pedido}}"))
                .containsExactly("pedido", "cliente");
    }

    @Test
    @DisplayName("an empty placeholder leaves no double space and no space before punctuation")
    void emptyValuesAreTidied() {
        Map<String, String> values = new HashMap<>();
        values.put("cliente", null);
        values.put("pedido", "TO-9");
        assertThat(CustomerMessageTemplates.render("Hola {{cliente}}, tu pedido {{pedido}} {{placa}} salió.", values))
                .isEqualTo("Hola, tu pedido TO-9 salió.");
    }

    @Test
    @DisplayName("the stored body shows a label where the link was - never the link (ADR-029 T2)")
    void redactedBodyHidesTheLink() {
        Map<String, String> values = new HashMap<>();
        values.put("pedido", "TO-1");
        values.put("enlace", "https://tms.example/t/SECRET");
        String stored = CustomerMessageTemplates.redactedBody("Pedido {{pedido}}: {{enlace}}", values);
        assertThat(stored).isEqualTo("Pedido TO-1: [enlace de seguimiento]").doesNotContain("SECRET");
    }
}
