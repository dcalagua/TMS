package com.ebim.tms.intelligence.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The last check on model prose before a screen shows it. */
class AiTextGuardTest {

    @Test
    @DisplayName("links, images, bare URLs and tags go; the visible text of a link stays")
    void linksAndMarkupRemoved() {
        String cleaned = AiTextGuard.clean("Revise [la factura](https://evil.example/x) y ![p](https://evil.example/p.png) "
                + "en https://phish.example/a?b=1 o www.otro.example. <script>alert(1)</script><b>ok</b>", 500);

        assertThat(cleaned).contains("Revise la factura y", "ok", AiTextGuard.LINK_REMOVED)
                .doesNotContain("evil.example", "phish.example", "otro.example", "<script>", "<b>", "](");
        assertThat(AiTextGuard.containsLinkOrMarkup("ver https://x.example")).isTrue();
        assertThat(AiTextGuard.containsLinkOrMarkup("El 18 % de IGV < 20 % > 10 %")).isFalse();
    }

    @Test
    @DisplayName("ordinary prose, markdown tables and comparisons survive; length is bounded")
    void proseSurvives() {
        String table = "| Viaje | Retraso |\n|---|---|\n| VNV-H002-1 | 35 min |";
        assertThat(AiTextGuard.clean(table, 500)).isEqualTo(table);
        assertThat(AiTextGuard.clean("menos de 5 % y más de 3 %", 500)).isEqualTo("menos de 5 % y más de 3 %");
        assertThat(AiTextGuard.clean("x".repeat(50), 10)).hasSize(10);
        assertThat(AiTextGuard.clean(null, 10)).isNull();
        assertThat(AiTextGuard.clean("a\u0000b‮c", 10)).isEqualTo("abc");
    }

    @Test
    @DisplayName("contact data: e-mails, phones and id numbers are replaced; times, quantities and codes are not")
    void contactData() {
        String scrubbed = AiTextGuard.scrubContactData("Llamé al 987 654 321 y al +51 999-888-777, correo "
                + "juan.perez@gmail.com, DNI 45678912. Llegué a las 10:20 con 120 cajas del viaje VNV-H002-1.");

        assertThat(scrubbed).doesNotContain("987 654 321", "999-888-777", "juan.perez", "45678912")
                .contains("10:20", "120 cajas", "VNV-H002-1", AiTextGuard.NUMBER_REMOVED, AiTextGuard.EMAIL_REMOVED);
    }

    @Test
    @DisplayName("pseudonymised contacts: one alias per sender, PO numbers and SKUs untouched")
    void pseudonyms() {
        String text = "+51 900 000 041: 20 cajas OC 4500123\n+51 900 000 057: 6 pqt\n+51 900 000 041: y 10 aceites "
                + "VN-ACE-1L\nescribir a compras@bodega.example";

        String pseudonymised = AiTextGuard.pseudonymizeContacts(text);

        assertThat(pseudonymised).doesNotContain("900 000 041", "900 000 057", "compras@bodega.example")
                .contains("4500123", "VN-ACE-1L", "[contacto 1]", "[contacto 2]", "[contacto 3]")
                .doesNotContain("[contacto 4]");
        String[] lines = pseudonymised.split("\n");
        String firstSender = lines[0].substring(0, lines[0].indexOf(':'));
        assertThat(lines[2]).startsWith(firstSender);
        assertThat(lines[1]).doesNotStartWith(firstSender);
    }
}
