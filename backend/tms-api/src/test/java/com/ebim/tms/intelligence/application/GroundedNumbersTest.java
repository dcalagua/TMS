package com.ebim.tms.intelligence.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** "No invented numbers": what counts as grounded, and what is caught. */
class GroundedNumbersTest {

    private static final String FACTS = """
            {"operatingDate":"2026-11-30","findings":[{"code":"STOPS_PAST_WINDOW","count":3,
             "worstExamples":[{"reference":"SH-000123 #2 CLI-01","metric":45},{"reference":"F001-000123","amount":1180.00,
             "currency":"PEN"}]},{"code":"DELAY_RISK","factors":["carrier late in this zone in 40% of past stops",
             "ratio 0.25"]},{"amount":18450.20},{"minutes":90}]}""";

    @Test
    @DisplayName("figures of the facts, as written or rounded, are grounded")
    void factsAreGrounded() {
        assertThat(GroundedNumbers.ungrounded("Hay 3 paradas fuera de ventana; la peor va 45 minutos tarde.", FACTS))
                .isEmpty();
        assertThat(GroundedNumbers.ungrounded("La factura F001-000123 suma S/ 1180.00 (o S/1.180,00, S/ 1 180).",
                FACTS)).isEmpty();
        assertThat(GroundedNumbers.ungrounded("Total S/ 18 450,20 en el mes.", FACTS)).isEmpty();
        assertThat(GroundedNumbers.ungrounded("La referencia SH-000123 #2 CLI-01 es la más urgente.", FACTS)).isEmpty();
    }

    @Test
    @DisplayName("a ratio said as a percentage, minutes said in hours, the date's parts: grounded")
    void readingsOfFacts() {
        assertThat(GroundedNumbers.ungrounded("un 25 % más lento y un 40 % de llegadas tarde", FACTS)).isEmpty();
        assertThat(GroundedNumbers.ungrounded("lleva 1.5 horas", FACTS)).isEmpty();
        assertThat(GroundedNumbers.ungrounded("el 30/11/2026, es decir el 2026-11-30", FACTS)).isEmpty();
    }

    @Test
    @DisplayName("an invented count, amount, time or shipment number is caught")
    void inventionsAreCaught() {
        assertThat(GroundedNumbers.ungrounded("Hay 12 paradas fuera de ventana.", FACTS)).containsExactly("12");
        assertThat(GroundedNumbers.ungrounded("Recargo de S/ 345.67 por peaje.", FACTS)).containsExactly("345.67");
        assertThat(GroundedNumbers.ungrounded("Revise también SH-009999.", FACTS)).containsExactly("SH-009999");
        assertThat(GroundedNumbers.ungrounded("Llegará a las 16:20.", FACTS)).contains("16:20");
    }

    @Test
    @DisplayName("a number the caller vouches for (a total it computed) is grounded; list markers are not figures")
    void allowedAndListMarkers() {
        assertThat(GroundedNumbers.ungrounded("En total 7 incidencias.", FACTS, List.of(7L))).isEmpty();
        assertThat(GroundedNumbers.ungrounded("1. Llame al cliente.\n2. Revise la ruta.", FACTS)).isEmpty();
        assertThat(GroundedNumbers.ungrounded("", FACTS)).isEmpty();
        assertThat(GroundedNumbers.ungrounded(null, FACTS)).isEmpty();
    }

    @Test
    @DisplayName("both decimal conventions are read")
    void readings() {
        assertThat(GroundedNumbers.readings("1.234,50")).extracting(Object::toString).contains("1234.50");
        assertThat(GroundedNumbers.readings("1,234.50")).extracting(Object::toString).contains("1234.50");
        assertThat(GroundedNumbers.readings("12,5")).extracting(Object::toString).contains("12.5");
    }
}
