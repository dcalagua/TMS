package com.ebim.tms.notification.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.notification.domain.CustomerMessageTemplates;
import com.ebim.tms.notification.domain.EmailTemplateKeys;
import com.ebim.tms.shared.notification.CustomerDisclosure;
import com.ebim.tms.shared.notification.CustomerNoticeType;
import com.ebim.tms.shared.reference.CashPaymentMethod;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The «Entregado» message's cash-on-delivery words and receipt link (V93, ADR-041). */
class CollectionPlaceholdersTest {

    @Test
    @DisplayName("what was paid reads as one Spanish sentence, credit apart, nothing when nothing was collected")
    void sentence() {
        assertThat(CustomerMessageComposer.collectionSentence("PEN", new BigDecimal("150"), BigDecimal.ZERO,
                List.of(CashPaymentMethod.CASH))).isEqualTo("Pagaste S/ 150.00 en efectivo.");
        assertThat(CustomerMessageComposer.collectionSentence("PEN", new BigDecimal("1234.5"), null,
                List.of(CashPaymentMethod.CASH, CashPaymentMethod.YAPE_PLIN)))
                .isEqualTo("Pagaste S/ 1,234.50 (Efectivo, Yape/Plin).");
        assertThat(CustomerMessageComposer.collectionSentence("USD", new BigDecimal("80"), new BigDecimal("20"),
                List.of(CashPaymentMethod.TRANSFER, CashPaymentMethod.CREDIT)))
                .isEqualTo("Pagaste US$ 80.00 por transferencia. Quedan US$ 20.00 a crédito.");
        assertThat(CustomerMessageComposer.collectionSentence("PEN", BigDecimal.ZERO, new BigDecimal("50"),
                List.of(CashPaymentMethod.CREDIT))).isEqualTo("Quedan S/ 50.00 a crédito.");
        assertThat(CustomerMessageComposer.collectionSentence("PEN", BigDecimal.ZERO, BigDecimal.ZERO, List.of()))
                .isNull();
        assertThat(CustomerDisclosure.money("EUR", new BigDecimal("3"))).isEqualTo("EUR 3.00");
    }

    @Test
    @DisplayName("the default «Entregado» says what was paid, and nothing when nothing was")
    void defaultDeliveredText() {
        String template = CustomerMessageTemplates.defaultBody(CustomerNoticeType.DELIVERED);
        Map<String, String> values = new HashMap<>();
        values.put("cliente", "María");
        values.put("pedido", "PED-1");
        values.put(CustomerMessageTemplates.COLLECTION_SENTENCE, "Pagaste S/ 150.00 en efectivo.");
        assertThat(CustomerMessageTemplates.render(template, values))
                .contains("fue entregado ✅ Pagaste S/ 150.00 en efectivo. ¿Cómo lo hicimos?");
        values.put(CustomerMessageTemplates.COLLECTION_SENTENCE, null);
        assertThat(CustomerMessageTemplates.render(template, values)).contains("fue entregado ✅ ¿Cómo lo hicimos?");
    }

    @Test
    @DisplayName("the receipt link is a known placeholder, offered to email, and redacted from the history")
    void receiptLink() {
        assertThat(CustomerMessageTemplates.unknownPlaceholders("{{monto_cobrado}} {{cobro}} {{constancia}}")).isEmpty();
        assertThat(EmailTemplateKeys.VARIABLES).contains("monto_cobrado", "cobro", "constancia");
        Map<String, String> values = new HashMap<>();
        values.put(CustomerMessageTemplates.RECEIPT_LINK, "https://tms.example/t/secret/constancia");
        String stored = CustomerMessageTemplates.redactedBody("Tu constancia: {{constancia}}", values);
        assertThat(stored).isEqualTo("Tu constancia: [constancia de entrega]").doesNotContain("secret");
    }
}
