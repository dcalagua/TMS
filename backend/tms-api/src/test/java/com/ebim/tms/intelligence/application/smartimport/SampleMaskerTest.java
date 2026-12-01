package com.ebim.tms.intelligence.application.smartimport;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** ADR-035 §5 for the importer: the model sees the shape of a cell, never the person or the street. */
class SampleMaskerTest {

    @Test
    @DisplayName("phones, emails and document numbers become patterns")
    void personal() {
        assertThat(SampleMasker.mask("+51 987 654 321")).isEqualTo("+99 999 999 999");
        assertThat(SampleMasker.mask("987654321")).isEqualTo("999999999");
        assertThat(SampleMasker.mask("ana.perez@cliente.pe")).isEqualTo("xxxxxxxxx@xxxxxxx.pe");
        assertThat(SampleMasker.mask("45781236")).isEqualTo("99999999");
        assertThat(SampleMasker.mask("20100047218")).isEqualTo("99999999999");
    }

    @Test
    @DisplayName("names and streets keep their shape; street types and list words stay readable")
    void text() {
        assertThat(SampleMasker.mask("Juan Pérez")).isEqualTo("Xxxx Xxxxx");
        assertThat(SampleMasker.mask("Av. Javier Prado Este 4200")).isEqualTo("Av. Xxxxxx Xxxxx Xxxx 9999");
        assertThat(SampleMasker.mask("Bodega")).isEqualTo("Bodega");
        assertThat(SampleMasker.mask("CLI-0001")).isEqualTo("XXX-9999");
        assertThat(SampleMasker.mask("ABC-123")).isEqualTo("XXX-999");
    }

    @Test
    @DisplayName("times, windows, dates and small quantities are kept - they identify nobody; coordinates lose precision")
    void kept() {
        assertThat(SampleMasker.mask("08:00-12:00")).isEqualTo("08:00-12:00");
        assertThat(SampleMasker.mask("8:30")).isEqualTo("8:30");
        assertThat(SampleMasker.mask("2026-12-05")).isEqualTo("2026-12-05");
        assertThat(SampleMasker.mask("1500")).isEqualTo("1500");
        assertThat(SampleMasker.mask("12,5")).isEqualTo("12,5");
        assertThat(SampleMasker.mask("-12.0464")).isEqualTo("-12.9999");
        assertThat(SampleMasker.mask("-77,04281")).isEqualTo("-77,99999");
        assertThat(SampleMasker.mask("  ")).isEmpty();
    }
}
