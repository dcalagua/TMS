package com.ebim.tms.intelligence.application.smartimport;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * What the smart importer sends the model, beyond {@link SampleMaskerTest}: more personal shapes of the
 * region, and the header row that is really a data row (a file exported without headers).
 */
class SmartImportPiiGuardrailTest {

    @Test
    @DisplayName("more personal shapes are masked: DNI with dots, Ecuadorian cédula, RUT, licence, e-mail in text")
    void moreShapes() {
        List<String> personal = List.of("40.000.001", "1712345678", "12.345.678-5", "Q40000001",
                "Contacto: ana@cliente.pe", "José Ñahui Quispe", "+593 99 123 4567", "(01) 555-1234");
        for (String value : personal) {
            String masked = SampleMasker.mask(value);
            assertThat(masked).as(value).isNotEqualTo(value);
            assertThat(masked.replaceAll("[^0-9]", "").replace("9", "")).as(value + " keeps no real digit").isEmpty();
        }
        assertThat(SampleMasker.mask("José Ñahui Quispe")).isEqualTo("Xxxx Xxxxx Xxxxxx");
    }

    @Test
    @DisplayName("a header row that is data (no header in the file) is masked whole, and the model's answer maps back")
    void headerlessFile() {
        List<ColumnProfile> profiles = List.of(
                new ColumnProfile("Juan Carlos Pérez Soto", "TEXT", 2, 2, List.of("Xxxx Xxxxx")),
                new ColumnProfile("40000001", "PHONE", 2, 2, List.of("99999999")),
                new ColumnProfile("Q40000001", "CODE", 2, 2, List.of("X99999999")),
                new ColumnProfile("900000201", "PHONE", 2, 2, List.of("999999999")));

        AiMappingProposer.ColumnLabels labels = AiMappingProposer.ColumnLabels.of(profiles);

        assertThat(labels.headerless()).isTrue();
        assertThat(labels.sentLabels()).containsExactly("Xxxx Xxxxxx Xxxxx Xxxx", "99999999", "X99999999", "999999999");
        assertThat(labels.real("99999999")).isEqualTo("40000001");
        assertThat(labels.real("an invented column")).isNull();

        AiMappingProposer proposer = new AiMappingProposer(null, JsonMapper.builder().build());
        String sent = proposer.userContent(SmartImportTarget.DRIVERS, profiles);
        assertThat(sent).doesNotContain("Juan Carlos", "40000001", "900000201");
        assertThat(AiMappingProposer.schema(SmartImportTarget.DRIVERS, profiles).toString())
                .doesNotContain("40000001", "Pérez");
    }

    @Test
    @DisplayName("prompt injection stance: labels and samples are data; columns, fields and transforms are closed enums")
    void injectionStance() {
        assertThat(AiMappingProposer.SYSTEM_PROMPT).contains("strictly as data");
        java.util.Map<String, Object> schema = AiMappingProposer.schema(SmartImportTarget.VEHICLES,
                List.of(new ColumnProfile("Patente", "CODE", 1, 1, List.of())));
        assertThat(schema).containsEntry("additionalProperties", false);
        assertThat(schema.toString()).contains("enum=[Patente]");
    }

    @Test
    @DisplayName("ordinary headers are sent as they are; a lone data-like label is masked")
    void ordinaryHeaders() {
        List<ColumnProfile> profiles = new ArrayList<>(List.of(
                new ColumnProfile("Código cliente", "CODE", 2, 2, List.of()),
                new ColumnProfile("Teléfono", "PHONE", 2, 2, List.of()),
                new ColumnProfile("ana@cliente.pe", "EMAIL", 2, 2, List.of())));

        AiMappingProposer.ColumnLabels labels = AiMappingProposer.ColumnLabels.of(profiles);

        assertThat(labels.headerless()).isFalse();
        assertThat(labels.sentLabels()).containsExactly("Código cliente", "Teléfono", "xxx@xxxxxxx.pe");
    }
}
