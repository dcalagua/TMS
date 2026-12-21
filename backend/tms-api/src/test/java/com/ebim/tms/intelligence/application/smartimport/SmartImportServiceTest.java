package com.ebim.tms.intelligence.application.smartimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ebim.tms.fleet.application.DriverService;
import com.ebim.tms.fleet.application.VehicleService;
import com.ebim.tms.intelligence.application.AiAssistant;
import com.ebim.tms.intelligence.application.AiBudgetExhaustedException;
import com.ebim.tms.intelligence.domain.AiAvailability;
import com.ebim.tms.intelligence.domain.AiContent;
import com.ebim.tms.intelligence.domain.AiFeatures;
import com.ebim.tms.intelligence.domain.AiRequest;
import com.ebim.tms.intelligence.domain.AiResult;
import com.ebim.tms.masterdata.application.LocationRequest;
import com.ebim.tms.masterdata.application.LocationService;
import com.ebim.tms.masterdata.application.LocationView;
import com.ebim.tms.orders.application.imports.OrderImportService;
import com.ebim.tms.shared.geocoding.GeocodingPort;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import com.ebim.tms.shared.settings.CompanySettings;
import com.ebim.tms.shared.settings.CompanySettingsPort;
import jakarta.validation.Validation;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.security.access.AccessDeniedException;
import tools.jackson.databind.json.JsonMapper;

/**
 * The importer end to end without a database: the AI-off path, what the model is (not) sent, Java's
 * validation of its answer, duplicates, the geocoding plan, permissions and commit idempotency. The
 * modules' services are mocks; {@code SmartImportApiIntegrationTest} runs the same flow on PostgreSQL.
 */
class SmartImportServiceTest {

    private static final UUID COMPANY = UUID.randomUUID();
    private static final Set<Permission> OFFICE = Set.of(Permission.MASTERDATA_LOCATION_MANAGE,
            Permission.INTELLIGENCE_COPILOT_READ);
    private static final CompanyScope SCOPE = scope(OFFICE, null);

    private static final String CSV = """
            Código cliente,Nombre,Dirección,Comuna/Distrito,Latitud,Longitud,Ventana horaria,Tiempo de servicio (min),Teléfono,Email
            VN-001,Bodega Santa Rosa,Av. Túpac Amaru 1550,COMAS,-11.9367,-77.0563,08:00-12:00,15,+51 987 654 321,compras@santarosa.pe
            VN-002,Minimarket Los Andes,Jr. Los Andes 245,Independencia,,,09:00-13:00,10,987123456,
            VN-003,Panadería El Trigal,Av. Universitaria 3020,Los Olivos,,,25:00-26:00,ocho,,correo-malo
            VN-002,Otra fila repetida,Calle 1,Lima,,,,,,
            """;

    private final AiAssistant assistant = mock(AiAssistant.class);
    private final ExistingMasters masters = mock(ExistingMasters.class);
    private final GeocodingPort geocoding = mock(GeocodingPort.class);
    private final LocationService locations = mock(LocationService.class);
    private final CompanySettingsPort settings = mock(CompanySettingsPort.class);
    private SmartImportService service;
    private ExistingMasters.Snapshot snapshot = ExistingMasters.Snapshot.empty();

    private static CompanyScope scope(Set<Permission> permissions, UUID carrier) {
        return new CompanyScope(COMPANY, "VN", "Grupo Valle Norte", "America/Lima", UUID.randomUUID(), "ORG", "Org",
                permissions, carrier);
    }

    @BeforeEach
    void setUp() {
        var mapper = JsonMapper.builder().build();
        var previewer = new SmartImportPreviewer(Validation.buildDefaultValidatorFactory().getValidator(), geocoding,
                mock(OrderImportService.class));
        var writer = new SmartImportWriter(locations, mock(VehicleService.class), mock(DriverService.class),
                mock(OrderImportService.class));
        service = new SmartImportService(new AiMappingProposer(assistant, mapper), masters, previewer, writer, settings,
                geocoding);
        when(settings.settingsOf(COMPANY)).thenReturn(CompanySettings.defaults());
        when(geocoding.isAvailable()).thenReturn(true);
        when(geocoding.providerName()).thenReturn("NOMINATIM");
        when(masters.snapshot(any(), any())).thenAnswer(invocation -> snapshot);
    }

    private SmartImportAnalysis analyze(boolean useAi) {
        return service.analyze(SCOPE, SmartImportTarget.CUSTOMERS, CSV.getBytes(StandardCharsets.UTF_8),
                "drivin-export-clientes.csv", ImportPreset.DRIVIN, useAi, null);
    }

    private static Map<Integer, PreviewRow> byRow(SmartImportAnalysis analysis) {
        return analysis.rows().stream().collect(Collectors.toMap(PreviewRow::rowNumber, Function.identity()));
    }

    @Test
    @DisplayName("AI off: the Drivin preset maps the file and every row is previewed; the model is never called")
    void aiOff() {
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.COMPANY_DISABLED);

        SmartImportAnalysis analysis = analyze(true);

        assertThat(analysis.aiStatus()).isEqualTo("COMPANY_DISABLED");
        assertThat(analysis.mappingSource()).isEqualTo(MappingSource.PRESET);
        assertThat(analysis.mappingBlocking()).isFalse();
        assertThat(analysis.rowCount()).isEqualTo(4);
        Map<Integer, PreviewRow> rows = byRow(analysis);
        PreviewRow first = rows.get(2);
        assertThat(first.status()).isEqualTo(RowStatus.VALID);
        assertThat(first.values()).containsEntry("code", "VN-001").containsEntry("district", "Comas")
                .containsEntry("windowStart", "08:00").containsEntry("windowEnd", "12:00")
                .containsEntry("type", "CUSTOMER").containsEntry("roles", "DESTINATION")
                .containsEntry("latitude", "-11.9367");
        assertThat(first.geocode().plan()).isEqualTo(PreviewRow.Geocode.Plan.HAS_COORDINATES);
        assertThat(rows.get(3).geocode().plan()).isEqualTo(PreviewRow.Geocode.Plan.WILL_GEOCODE);
        assertThat(rows.get(3).geocode().query()).contains("Jr. Los Andes 245", "Independencia");
        PreviewRow broken = rows.get(4);
        assertThat(broken.status()).isEqualTo(RowStatus.ERROR);
        assertThat(broken.issues()).extracting(RowIssue::code)
                .contains("INVALID_RANGE", "INVALID_NUMBER", "INVALID_EMAIL");
        assertThat(rows.get(5).status()).isEqualTo(RowStatus.ERROR);
        assertThat(rows.get(5).duplicate().kind()).isEqualTo(PreviewRow.Duplicate.Kind.IN_FILE);
        assertThat(analysis.summary().valid() + analysis.summary().warnings()).isEqualTo(2);
        assertThat(analysis.geocoding().toGeocode()).isEqualTo(3);
        verify(assistant, never()).complete(any(), any());

        SmartImportAnalysis presetOnly = analyze(false);
        assertThat(presetOnly.aiStatus()).isEqualTo("NOT_REQUESTED");
    }

    @Test
    @DisplayName("AI on: the model gets labels and masked samples only; Java drops what it got wrong")
    void aiOn() {
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.ENABLED);
        when(assistant.complete(eq(SCOPE), any())).thenReturn(AiResult.ok("""
                {"mappings":[
                  {"column":"Código cliente","field":"code","transform":"UPPERCASE","confidence":"HIGH","reason":"Es el código"},
                  {"column":"Nombre","field":"name","transform":"NONE","confidence":"HIGH","reason":"Nombre del cliente"},
                  {"column":"Comuna/Distrito","field":"district","transform":"DISTRICT","confidence":"HIGH","reason":"Comuna"},
                  {"column":"Ventana horaria","field":"windowStart","transform":"RANGE_START","confidence":"MEDIUM","reason":"Ventana"},
                  {"column":"Ventana horaria","field":"windowEnd","transform":"RANGE_END","confidence":"MEDIUM","reason":"Ventana"},
                  {"column":"Latitud","field":"latitude","transform":"TONNES_TO_KG","confidence":"LOW","reason":"Mal"},
                  {"column":"Teléfono","field":"IGNORE","transform":"NONE","confidence":"LOW","reason":""}
                ],"notes":["Revise la columna Email."]}""", "scripted", 900, 200));

        SmartImportAnalysis analysis = analyze(true);

        assertThat(analysis.aiStatus()).isEqualTo("GENERATED");
        assertThat(analysis.mappingSource()).isEqualTo(MappingSource.AI);
        assertThat(analysis.aiNotes()).containsExactly("Revise la columna Email.");
        Map<String, ColumnMapping> mapping = analysis.mapping().stream()
                .collect(Collectors.toMap(ColumnMapping::field, Function.identity()));
        assertThat(mapping.get("code").source()).isEqualTo(MappingSource.AI);
        assertThat(mapping.get("code").reason()).isEqualTo("Es el código");
        // The model's latitude line was a misfit: dropped, said so, and the preset's line took its place.
        assertThat(analysis.mappingIssues()).extracting(MappingIssue::code).contains("AI_LINE_DROPPED");
        assertThat(mapping.get("latitude").source()).isEqualTo(MappingSource.PRESET);
        assertThat(mapping.get("latitude").transform()).isEqualTo(ImportTransform.NONE);
        // The model ignored the phone; the preset still offers it, the person decides.
        assertThat(mapping.get("contactPhone").column()).isEqualTo("Teléfono");

        ArgumentCaptor<AiRequest> sent = ArgumentCaptor.forClass(AiRequest.class);
        verify(assistant).complete(eq(SCOPE), sent.capture());
        AiRequest request = sent.getValue();
        assertThat(request.feature()).isEqualTo(AiFeatures.SMART_IMPORT_MAPPING);
        String text = ((AiContent.Text) request.content().get(0)).text();
        assertThat(text).contains("Código cliente", "Comuna/Distrito", "08:00-12:00", "CUSTOMERS")
                .doesNotContain("987 654 321", "987123456", "compras@santarosa.pe", "santarosa", "Túpac", "Amaru",
                        "Bodega Santa Rosa", "Minimarket", "Los Andes", "VN-001", COMPANY.toString());
        assertThat(text).contains("+99 999 999 999", "xxxxxxx@xxxxxxxxx.pe");
        @SuppressWarnings("unchecked")
        Map<String, Object> line = (Map<String, Object>) ((Map<String, Object>) ((Map<String, Object>) request
                .responseSchema().get("properties")).get("mappings")).get("items");
        assertThat(line.toString()).contains("Código cliente", "windowStart", "IGNORE", "RANGE_START");
    }

    @Test
    @DisplayName("a spent budget, a refusal or no copilot permission: the preset answers instead of an error")
    void degrades() {
        when(assistant.availability(any(), anyString())).thenReturn(AiAvailability.ENABLED);
        when(assistant.complete(any(), any())).thenThrow(new AiBudgetExhaustedException());
        assertThat(analyze(true).aiStatus()).isEqualTo("BUDGET_EXHAUSTED");
        assertThat(analyze(true).mappingSource()).isEqualTo(MappingSource.PRESET);

        CompanyScope noCopilot = scope(Set.of(Permission.MASTERDATA_LOCATION_MANAGE), null);
        SmartImportAnalysis analysis = service.analyze(noCopilot, SmartImportTarget.CUSTOMERS,
                CSV.getBytes(StandardCharsets.UTF_8), "x.csv", ImportPreset.AUTO, true, null);
        assertThat(analysis.aiStatus()).isEqualTo("NOT_PERMITTED");
        verify(assistant, times(2)).complete(any(), any());
    }

    @Test
    @DisplayName("the target's own manage permission is required; carrier users never import masters")
    void permissions() {
        CompanyScope fleetOnly = scope(Set.of(Permission.FLEET_VEHICLE_MANAGE, Permission.INTELLIGENCE_COPILOT_READ),
                null);
        byte[] content = CSV.getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> service.analyze(fleetOnly, SmartImportTarget.CUSTOMERS, content, "x.csv", null, true,
                null)).isInstanceOf(AccessDeniedException.class);
        CompanyScope carrier = scope(OFFICE, UUID.randomUUID());
        assertThatThrownBy(() -> service.analyze(carrier, SmartImportTarget.LOCATIONS, content, "x.csv", null, true,
                null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.commit(fleetOnly, new SmartImportCommitRequest(SmartImportTarget.LOCATIONS,
                "a".repeat(64), null, List.of(new SmartImportCommitRequest.Row(2, Map.of("name", "X"))))))
                .isInstanceOf(AccessDeniedException.class);
        verify(locations, never()).create(any(), any());
    }

    @Test
    @DisplayName("duplicates: same code in the master is skipped, same name and address under another code is flagged")
    void duplicates() {
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.COMPANY_DISABLED);
        Map<String, ExistingMasters.Entry> byCode = new HashMap<>();
        byCode.put("VN-001", new ExistingMasters.Entry("VN-001", "Bodega Santa Rosa", "x"));
        Map<String, ExistingMasters.Entry> bySecondary = new HashMap<>();
        bySecondary.put(ExistingMasters.nameAddressKey("MINIMARKET LOS ANDES", "Jiron Los Andes 245"),
                new ExistingMasters.Entry("CLI-77", "Minimarket Los Andes", null));
        snapshot = new ExistingMasters.Snapshot(byCode, bySecondary, Map.of(), Map.of(), Map.of(), true);

        Map<Integer, PreviewRow> rows = byRow(analyze(false));

        assertThat(rows.get(2).status()).isEqualTo(RowStatus.DUPLICATE);
        assertThat(rows.get(2).duplicate().existingCode()).isEqualTo("VN-001");
        assertThat(rows.get(3).status()).isEqualTo(RowStatus.WARNING);
        assertThat(rows.get(3).duplicate().kind()).isEqualTo(PreviewRow.Duplicate.Kind.NAME_ADDRESS);
        assertThat(rows.get(3).duplicate().existingCode()).isEqualTo("CLI-77");
    }

    @Test
    @DisplayName("commit: written through LocationService, then skipped on the second send - nothing twice")
    void commitIsIdempotent() {
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.COMPANY_DISABLED);
        String noCodes = """
                Nombre,Dirección,Comuna
                Bodega Santa Rosa,Av. Túpac Amaru 1550,Comas
                """;
        SmartImportAnalysis first = service.analyze(SCOPE, SmartImportTarget.CUSTOMERS,
                noCodes.getBytes(StandardCharsets.UTF_8), "a.csv", ImportPreset.AUTO, false, null);
        SmartImportAnalysis again = service.analyze(SCOPE, SmartImportTarget.CUSTOMERS,
                noCodes.getBytes(StandardCharsets.UTF_8), "a.csv", ImportPreset.AUTO, false, null);
        String code = first.rows().get(0).values().get("code");
        assertThat(code).startsWith("IMP-").endsWith("-2").isEqualTo(again.rows().get(0).values().get("code"));
        assertThat(first.rows().get(0).issues()).extracting(RowIssue::code).contains("AUTO_CODE");

        LocationView created = mock(LocationView.class);
        UUID id = UUID.randomUUID();
        when(created.id()).thenReturn(id);
        when(locations.create(eq(SCOPE), any())).thenReturn(created);
        SmartImportCommitRequest request = new SmartImportCommitRequest(SmartImportTarget.CUSTOMERS, first.fileHash(),
                ImportPreset.AUTO, List.of(
                        new SmartImportCommitRequest.Row(2, first.rows().get(0).values()),
                        new SmartImportCommitRequest.Row(3, Map.of("name", "Sin tipo", "type", "nave", "roles", "x"))));

        SmartImportCommitReport report = service.commit(SCOPE, request);

        assertThat(report.created()).isEqualTo(1);
        assertThat(report.failed()).isEqualTo(1);
        assertThat(report.withoutCoordinates()).isEqualTo(1);
        assertThat(report.rows().get(0).id()).isEqualTo(id);
        assertThat(report.rows().get(1).issues()).extracting(RowIssue::code).contains("INVALID_VALUE");
        ArgumentCaptor<LocationRequest> written = ArgumentCaptor.forClass(LocationRequest.class);
        verify(locations).create(eq(SCOPE), written.capture());
        assertThat(written.getValue().code()).isEqualTo(code);
        assertThat(written.getValue().type().name()).isEqualTo("CUSTOMER");
        assertThat(written.getValue().country()).isEqualTo(CompanySettings.defaults().defaultCountry());
        assertThat(written.getValue().timeZone()).isEqualTo("America/Lima");
        assertThat(written.getValue().district()).isEqualTo("Comas");

        // The same batch again (a retry, a double click): the code now exists, so it is a no-op.
        snapshot = new ExistingMasters.Snapshot(Map.of(code, new ExistingMasters.Entry(code, "Bodega Santa Rosa", "")),
                Map.of(), Map.of(), Map.of(), Map.of(), true);
        SmartImportCommitReport second = service.commit(SCOPE, request);
        assertThat(second.created()).isZero();
        assertThat(second.skipped()).isEqualTo(1);
        verify(locations, times(1)).create(any(), any());
    }

    @Test
    @DisplayName("the usual receiving window of a location is kept in its delivery instructions")
    void windowIntoInstructions() {
        Map<String, String> values = Map.of("name", "X", "type", "CUSTOMER", "roles", "DESTINATION",
                "windowStart", "08:00", "windowEnd", "12:00", "deliveryInstructions", "Tocar timbre");
        LocationRequest request = MasterRequests.location(SmartImportTarget.CUSTOMERS, values, 2,
                new MasterRequests.Context("b".repeat(64), "PE", "America/Lima", "DRIVIN",
                        ExistingMasters.Snapshot.empty()));
        assertThat(request.deliveryInstructions()).isEqualTo("Horario de recepción 08:00-12:00. Tocar timbre");
        assertThat(request.code()).isEqualTo("IMP-BBBBBBBB-2");
        assertThat(MasterRequests.country("Perú", "CL")).isEqualTo("PE");
        assertThat(MasterRequests.country("", "CL")).isEqualTo("CL");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"drivin-export-clientes.csv", "drivin-export-clientes.xlsx"})
    @DisplayName("the «Grupo Valle Norte» demo export reads as the demo script says, with AI off")
    void demoSample(String fileName) throws Exception {
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.COMPANY_DISABLED);
        Path sample = Path.of("../../docs/demo/valle-norte-samples", fileName);
        SmartImportAnalysis analysis = service.analyze(SCOPE, SmartImportTarget.CUSTOMERS, Files.readAllBytes(sample),
                fileName, ImportPreset.DRIVIN, true, null);

        assertThat(analysis.mappingBlocking()).isFalse();
        assertThat(analysis.unusedColumns()).isEmpty();
        assertThat(analysis.summary().total()).isEqualTo(16);
        assertThat(analysis.summary().valid()).isEqualTo(11);
        assertThat(analysis.summary().warnings()).isEqualTo(1);
        assertThat(analysis.summary().errors()).isEqualTo(4);
        Map<Integer, PreviewRow> rows = byRow(analysis);
        assertThat(rows.get(6).values()).containsEntry("windowStart", "08:00").containsEntry("windowEnd", "13:00");
        assertThat(rows.get(4).values()).containsEntry("district", "Los Olivos");
        assertThat(rows.get(11).issues()).extracting(RowIssue::code).contains("INVALID_RANGE");
        assertThat(rows.get(12).issues()).extracting(RowIssue::code).contains("INVALID_NUMBER");
        assertThat(rows.get(13).issues()).extracting(RowIssue::code).contains("INVALID_EMAIL");
        assertThat(rows.get(14).issues()).extracting(RowIssue::code).contains("POSSIBLE_DUPLICATE_IN_FILE");
        assertThat(rows.get(15).issues()).extracting(RowIssue::code).contains("DUPLICATE_IN_FILE");
        assertThat(analysis.geocoding().toGeocode()).isEqualTo(6);
    }
}
