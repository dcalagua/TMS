package com.ebim.tms.intelligence.application.smartimport;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The cell readers and the closed set of transforms the model may choose from. */
class ImportTransformTest {

    private static String apply(ImportTransform transform, String raw) {
        ImportTransform.Result result = transform.apply(raw);
        return result.error() != null ? "!" + result.error() : result.value();
    }

    @Test
    @DisplayName("a window column splits into start and end, however it is written")
    void windows() {
        assertThat(apply(ImportTransform.RANGE_START, "08:00-12:00")).isEqualTo("08:00");
        assertThat(apply(ImportTransform.RANGE_END, "08:00-12:00")).isEqualTo("12:00");
        assertThat(apply(ImportTransform.RANGE_START, "8 a 13")).isEqualTo("08:00");
        assertThat(apply(ImportTransform.RANGE_END, "8 a 13")).isEqualTo("13:00");
        assertThat(apply(ImportTransform.RANGE_END, "09:30 – 17:45")).isEqualTo("17:45");
        assertThat(apply(ImportTransform.RANGE_END, "8am/1pm")).isEqualTo("13:00");
        assertThat(apply(ImportTransform.RANGE_START, "todo el día")).isEqualTo("!INVALID_RANGE");
        assertThat(ImportTransform.RANGE_START.apply(" ").value()).isNull();
    }

    @Test
    @DisplayName("unit conversions to kg, m3 and minutes")
    void units() {
        assertThat(apply(ImportTransform.TONNES_TO_KG, "3,5")).isEqualTo("3500");
        assertThat(apply(ImportTransform.GRAMS_TO_KG, "2500")).isEqualTo("2.5");
        assertThat(apply(ImportTransform.LITRES_TO_M3, "1.200,5")).isEqualTo("1.2005");
        assertThat(apply(ImportTransform.CM3_TO_M3, "500000")).isEqualTo("0.5");
        assertThat(apply(ImportTransform.HOURS_TO_MINUTES, "0.5")).isEqualTo("30");
        assertThat(apply(ImportTransform.SECONDS_TO_MINUTES, "900")).isEqualTo("15");
        assertThat(apply(ImportTransform.TONNES_TO_KG, "mucho")).isEqualTo("!INVALID_NUMBER");
    }

    @Test
    @DisplayName("names, districts, coordinates and digits")
    void text() {
        assertThat(apply(ImportTransform.SPLIT_FIRST_NAME, "Juan Carlos Pérez Soto")).isEqualTo("Juan Carlos");
        assertThat(apply(ImportTransform.SPLIT_LAST_NAME, "Juan Carlos Pérez Soto")).isEqualTo("Pérez Soto");
        assertThat(apply(ImportTransform.SPLIT_FIRST_NAME, "Quispe Mamani, Rosa")).isEqualTo("Rosa");
        assertThat(apply(ImportTransform.SPLIT_LAST_NAME, "Ana Torres")).isEqualTo("Torres");
        assertThat(apply(ImportTransform.DISTRICT, "DISTRITO DE  SAN JUAN DE LURIGANCHO"))
                .isEqualTo("San Juan de Lurigancho");
        assertThat(apply(ImportTransform.DISTRICT, "comuna de providencia")).isEqualTo("Providencia");
        assertThat(apply(ImportTransform.LATLNG_LAT, "-12.0464, -77.0428")).isEqualTo("-12.0464");
        assertThat(apply(ImportTransform.LATLNG_LNG, "(-12,0464; -77,0428)")).isEqualTo("-77.0428");
        assertThat(apply(ImportTransform.LATLNG_LNG, "-12,0464, -77,0428")).isEqualTo("-77.0428");
        assertThat(apply(ImportTransform.DIGITS, "+51 987-654-321")).isEqualTo("+51987654321");
        assertThat(apply(ImportTransform.DIGITS, "12.345.678-9")).isEqualTo("123456789");
        assertThat(apply(ImportTransform.UPPERCASE, " abc-123 ")).isEqualTo("ABC-123");
    }

    @Test
    @DisplayName("numbers with either separator; a lone three-digit group is flagged as ambiguous")
    void numbers() {
        assertThat(CellValues.number("1.234,5").orElseThrow().value()).isEqualByComparingTo("1234.5");
        assertThat(CellValues.number("1,234.5").orElseThrow().value()).isEqualByComparingTo("1234.5");
        assertThat(CellValues.number("12,5 kg").orElseThrow().value()).isEqualByComparingTo("12.5");
        assertThat(CellValues.number("-12,0464").orElseThrow().value()).isEqualByComparingTo("-12.0464");
        assertThat(CellValues.number("1,500").orElseThrow().ambiguous()).isTrue();
        assertThat(CellValues.number("1,500").orElseThrow().value()).isEqualByComparingTo("1500");
        assertThat(CellValues.number("1.5").orElseThrow().ambiguous()).isFalse();
        assertThat(CellValues.number("doce")).isEmpty();
        assertThat(CellValues.number("12,")).isEmpty();
    }

    @Test
    @DisplayName("times, dates and Excel serials")
    void timesAndDates() {
        assertThat(CellValues.time("8")).contains("08:00");
        assertThat(CellValues.time("8:30 pm")).contains("20:30");
        assertThat(CellValues.time("0830")).contains("08:30");
        assertThat(CellValues.time("08h30")).contains("08:30");
        assertThat(CellValues.time("08:00:00")).contains("08:00");
        assertThat(CellValues.time("0.5")).contains("12:00");
        assertThat(CellValues.time("24:00")).contains("23:59");
        assertThat(CellValues.time("25:00")).isEmpty();
        assertThat(CellValues.date("05/12/2026")).contains(LocalDate.of(2026, 12, 5));
        assertThat(CellValues.date("5-12-26")).contains(LocalDate.of(2026, 12, 5));
        assertThat(CellValues.date("2026-12-05")).contains(LocalDate.of(2026, 12, 5));
        assertThat(CellValues.date("46361")).contains(LocalDate.of(2026, 12, 5));
        assertThat(CellValues.date("31/02/2026")).isEmpty();
    }

    @Test
    @DisplayName("a transform only feeds the fields it fits - kinds and units")
    void compatibility() {
        TargetField weight = SmartImportSchema.field(SmartImportTarget.VEHICLES, "maxWeightOverrideKg").orElseThrow();
        TargetField volume = SmartImportSchema.field(SmartImportTarget.VEHICLES, "maxVolumeOverrideM3").orElseThrow();
        TargetField start = SmartImportSchema.field(SmartImportTarget.LOCATIONS, "windowStart").orElseThrow();
        TargetField district = SmartImportSchema.field(SmartImportTarget.LOCATIONS, "district").orElseThrow();
        assertThat(ImportTransform.TONNES_TO_KG.appliesTo(weight)).isTrue();
        assertThat(ImportTransform.TONNES_TO_KG.appliesTo(volume)).isFalse();
        assertThat(ImportTransform.LITRES_TO_M3.appliesTo(volume)).isTrue();
        assertThat(ImportTransform.RANGE_START.appliesTo(start)).isTrue();
        assertThat(ImportTransform.RANGE_START.appliesTo(district)).isFalse();
        assertThat(ImportTransform.DISTRICT.appliesTo(district)).isTrue();
        assertThat(ImportTransform.DISTRICT.appliesTo(weight)).isFalse();
        assertThat(ImportTransform.NONE.appliesTo(weight)).isTrue();
    }
}
