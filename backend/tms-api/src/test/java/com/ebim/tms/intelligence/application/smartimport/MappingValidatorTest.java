package com.ebim.tms.intelligence.application.smartimport;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Java decides: a mapping is checked against the target schema and the file, whoever proposed it. */
class MappingValidatorTest {

    /** A Drivin-style customer export: Spanish headers, a window in one column, a comuna. */
    static final List<List<String>> DRIVIN_CUSTOMERS = List.of(
            List.of("Código cliente", "Nombre", "Dirección", "Comuna/Distrito", "Latitud", "Longitud",
                    "Ventana horaria", "Tiempo de servicio (min)", "Teléfono", "Email", "Observaciones"),
            List.of("VN-001", "Bodega Santa Rosa", "Av. Túpac Amaru 1550", "COMAS", "-11.9367", "-77.0563",
                    "08:00-12:00", "15", "+51 987 654 321", "compras@santarosa.pe", "Dejar en almacén"),
            List.of("VN-002", "Minimarket Los Andes", "Jr. Los Andes 245", "distrito de independencia", "", "",
                    "09:00-13:00", "10", "987123456", "", ""));

    static SourceGrid grid(List<List<String>> raw) {
        return SourceGrid.of(raw, "a".repeat(64));
    }

    private static Map<String, ColumnMapping> byField(List<ColumnMapping> mapping) {
        return mapping.stream().collect(Collectors.toMap(ColumnMapping::field, Function.identity()));
    }

    @Test
    @DisplayName("the Drivin preset maps a Drivin-like export with no model: codes, comuna, window split, defaults")
    void drivinPreset() {
        SourceGrid grid = grid(DRIVIN_CUSTOMERS);
        List<ColumnMapping> mapping = MappingPresets.suggest(SmartImportTarget.CUSTOMERS, grid, ImportPreset.DRIVIN);
        Map<String, ColumnMapping> lines = byField(mapping);

        assertThat(lines.get("code").column()).isEqualTo("Código cliente");
        assertThat(lines.get("code").confidence()).isEqualTo(MappingConfidence.HIGH);
        assertThat(lines.get("name").column()).isEqualTo("Nombre");
        assertThat(lines.get("district").column()).isEqualTo("Comuna/Distrito");
        assertThat(lines.get("district").transform()).isEqualTo(ImportTransform.DISTRICT);
        assertThat(lines.get("windowStart").transform()).isEqualTo(ImportTransform.RANGE_START);
        assertThat(lines.get("windowEnd").transform()).isEqualTo(ImportTransform.RANGE_END);
        assertThat(lines.get("windowEnd").column()).isEqualTo("Ventana horaria");
        assertThat(lines.get("serviceTimeMinutes").column()).isEqualTo("Tiempo de servicio (min)");
        assertThat(lines.get("contactPhone").column()).isEqualTo("Teléfono");
        assertThat(lines.get("contactEmail").column()).isEqualTo("Email");
        assertThat(lines.get("deliveryInstructions").column()).isEqualTo("Observaciones");
        assertThat(lines.get("type").constant()).isEqualTo("CUSTOMER");
        assertThat(lines.get("roles").constant()).isEqualTo("DESTINATION");
        assertThat(mapping).allMatch(line -> line.source() == MappingSource.PRESET);

        MappingValidator.Check check = MappingValidator.validate(SmartImportTarget.CUSTOMERS, grid.headers(), mapping);
        assertThat(check.blocking()).isFalse();
        assertThat(check.unusedColumns()).isEmpty();
    }

    @Test
    @DisplayName("the auto preset reads units from the header and a full name as two fields")
    void unitsAndNames() {
        SourceGrid vehicles = grid(List.of(
                List.of("Patente", "Tipo de vehículo", "Capacidad (ton)", "Capacidad m3"),
                List.of("abc-123", "C2", "3,5", "18")));
        Map<String, ColumnMapping> lines = byField(MappingPresets.suggest(SmartImportTarget.VEHICLES, vehicles,
                ImportPreset.AUTO));
        assertThat(lines.get("licensePlate").transform()).isEqualTo(ImportTransform.UPPERCASE);
        assertThat(lines.get("maxWeightOverrideKg").transform()).isEqualTo(ImportTransform.TONNES_TO_KG);
        assertThat(lines.get("maxVolumeOverrideM3").column()).isEqualTo("Capacidad m3");
        assertThat(lines.get("vehicleTypeCode").column()).isEqualTo("Tipo de vehículo");
        assertThat(lines.get("availabilityStatus").constant()).isEqualTo("AVAILABLE");

        SourceGrid drivers = grid(List.of(
                List.of("Conductor", "DNI", "Licencia"),
                List.of("Juan Carlos Pérez Soto", "45781236", "Q45781236")));
        Map<String, ColumnMapping> driverLines = byField(MappingPresets.suggest(SmartImportTarget.DRIVERS, drivers,
                ImportPreset.AUTO));
        assertThat(driverLines.get("firstName").transform()).isEqualTo(ImportTransform.SPLIT_FIRST_NAME);
        assertThat(driverLines.get("lastName").transform()).isEqualTo(ImportTransform.SPLIT_LAST_NAME);
        assertThat(driverLines.get("documentNumber").column()).isEqualTo("DNI");
        assertThat(driverLines.get("documentType").constant()).isEqualTo("DNI");
    }

    @Test
    @DisplayName("unknown fields and columns, misfit transforms and bad constants are errors and are dropped")
    void rejects() {
        List<String> headers = List.of("Código", "Nombre", "Lat", "Peso");
        MappingValidator.Check check = MappingValidator.validate(SmartImportTarget.LOCATIONS, headers, List.of(
                ColumnMapping.column("code", "Código", ImportTransform.NONE, MappingConfidence.HIGH, MappingSource.AI, null),
                ColumnMapping.column("name", "Nombre", ImportTransform.NONE, MappingConfidence.HIGH, MappingSource.AI, null),
                ColumnMapping.column("name", "Peso", ImportTransform.NONE, MappingConfidence.LOW, MappingSource.AI, null),
                ColumnMapping.column("password", "Nombre", ImportTransform.NONE, MappingConfidence.LOW, MappingSource.AI, null),
                ColumnMapping.column("address", "Ciudad inventada", ImportTransform.NONE, MappingConfidence.LOW,
                        MappingSource.AI, null),
                ColumnMapping.column("latitude", "Lat", ImportTransform.TONNES_TO_KG, MappingConfidence.LOW,
                        MappingSource.AI, null),
                new ColumnMapping("type", null, null, "nave espacial", null, MappingSource.MANUAL, null),
                new ColumnMapping("roles", null, null, "Origen y destino", null, MappingSource.MANUAL, null)));

        assertThat(check.issues()).extracting(MappingIssue::code).contains("DUPLICATE_FIELD", "UNKNOWN_FIELD",
                "UNKNOWN_COLUMN", "TRANSFORM_NOT_ALLOWED", "INVALID_CONSTANT", "REQUIRED_FIELD_UNMAPPED");
        assertThat(check.blocking()).isTrue();
        Map<String, ColumnMapping> kept = byField(check.mapping());
        assertThat(kept).containsKeys("code", "name", "roles").doesNotContainKeys("password", "address", "latitude", "type");
        assertThat(kept.get("name").column()).isEqualTo("Nombre");
        assertThat(kept.get("roles").constant()).isEqualTo("ORIGIN,DESTINATION");
        assertThat(check.unusedColumns()).containsExactly("Lat", "Peso");
    }

    @Test
    @DisplayName("generated codes are information, a half coordinate pair blocks, a reused column warns")
    void pairsAndCodes() {
        List<String> headers = List.of("Nombre", "Latitud", "DNI");
        MappingValidator.Check locations = MappingValidator.validate(SmartImportTarget.LOCATIONS, headers, List.of(
                ColumnMapping.column("name", "Nombre", ImportTransform.NONE, MappingConfidence.HIGH, MappingSource.PRESET, null),
                ColumnMapping.column("latitude", "Latitud", ImportTransform.NONE, MappingConfidence.HIGH,
                        MappingSource.PRESET, null),
                ColumnMapping.constant("type", "Cliente", MappingSource.MANUAL),
                ColumnMapping.constant("roles", "destino", MappingSource.MANUAL)));
        assertThat(locations.issues()).extracting(MappingIssue::code).contains("AUTO_CODE", "PAIR_INCOMPLETE");
        assertThat(byField(locations.mapping()).get("type").constant()).isEqualTo("CUSTOMER");
        assertThat(locations.blocking()).isTrue();

        MappingValidator.Check drivers = MappingValidator.validate(SmartImportTarget.DRIVERS, headers, List.of(
                ColumnMapping.column("firstName", "Nombre", ImportTransform.SPLIT_FIRST_NAME, null, MappingSource.MANUAL, null),
                ColumnMapping.column("lastName", "Nombre", ImportTransform.SPLIT_LAST_NAME, null, MappingSource.MANUAL, null),
                ColumnMapping.column("documentNumber", "DNI", ImportTransform.DIGITS, null, MappingSource.MANUAL, null),
                ColumnMapping.column("licenseNumber", "DNI", ImportTransform.NONE, null, MappingSource.MANUAL, null),
                ColumnMapping.constant("documentType", "DNI", MappingSource.MANUAL)));
        assertThat(drivers.blocking()).isFalse();
        assertThat(drivers.issues()).extracting(MappingIssue::code)
                .contains("CODE_FROM_DOCUMENT", "COLUMN_REUSED")
                .doesNotContain("REQUIRED_FIELD_UNMAPPED");
        // The split pair on "Nombre" is one reading, not a reuse.
        assertThat(drivers.issues()).filteredOn(issue -> "COLUMN_REUSED".equals(issue.code()))
                .extracting(MappingIssue::column).containsExactly("DNI");
    }

    @Test
    @DisplayName("preset lines fill only what the model left empty, never a column it already took")
    void completesProposal() {
        SourceGrid grid = grid(DRIVIN_CUSTOMERS);
        List<ColumnMapping> preset = MappingPresets.suggest(SmartImportTarget.CUSTOMERS, grid, ImportPreset.AUTO);
        List<ColumnMapping> ai = List.of(
                ColumnMapping.column("name", "Observaciones", ImportTransform.NONE, MappingConfidence.LOW,
                        MappingSource.AI, "Quizá"),
                ColumnMapping.column("code", "Código cliente", ImportTransform.UPPERCASE, MappingConfidence.HIGH,
                        MappingSource.AI, "Es el código"));
        Map<String, ColumnMapping> merged = byField(MappingPresets.complete(SmartImportTarget.CUSTOMERS, ai, preset));
        assertThat(merged.get("name").column()).isEqualTo("Observaciones");
        assertThat(merged.get("name").source()).isEqualTo(MappingSource.AI);
        assertThat(merged.get("code").transform()).isEqualTo(ImportTransform.UPPERCASE);
        assertThat(merged).doesNotContainKey("deliveryInstructions");
        assertThat(merged.get("district").source()).isEqualTo(MappingSource.PRESET);
        assertThat(merged.get("type").constant()).isEqualTo("CUSTOMER");
    }
}
