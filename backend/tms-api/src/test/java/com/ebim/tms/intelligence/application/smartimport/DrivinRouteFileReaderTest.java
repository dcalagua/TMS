package com.ebim.tms.intelligence.application.smartimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ebim.tms.intelligence.application.smartimport.DrivinRouteFileReader.DrivinRouteFile;
import com.ebim.tms.intelligence.application.smartimport.DrivinRouteFileReader.StopRow;
import com.ebim.tms.intelligence.application.smartimport.DrivinRoutesPreset.Field;
import com.ebim.tms.shared.api.InvalidRequestException;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DrivinRouteFileReaderTest {

    private static final Path SAMPLES = Path.of("../../docs/demo/valle-norte-samples");

    private static DrivinRouteFile csv(String text, Map<Field, String> overrides) {
        return DrivinRouteFileReader.read(text.getBytes(StandardCharsets.UTF_8), "rutas.csv", overrides);
    }

    @Test
    void presetRecognisesTheDrivinRouteHeaders() {
        Map<Field, String> mapping = DrivinRoutesPreset.propose(List.of("Ruta", "Patente", "Secuencia",
                "Código cliente", "Cliente", "Dirección", "Comuna", "Latitud", "Longitud", "Ventana inicio",
                "Ventana fin", "Tiempo de servicio (min)", "Peso (kg)", "Volumen m3", "Km ruta", "Capacidad (ton)",
                "Latitud origen", "Longitud origen"));

        assertThat(mapping).containsEntry(Field.ROUTE, "Ruta").containsEntry(Field.VEHICLE, "Patente")
                .containsEntry(Field.SEQUENCE, "Secuencia").containsEntry(Field.CUSTOMER_CODE, "Código cliente")
                .containsEntry(Field.CUSTOMER_NAME, "Cliente").containsEntry(Field.ADDRESS, "Dirección")
                .containsEntry(Field.DISTRICT, "Comuna").containsEntry(Field.LATITUDE, "Latitud")
                .containsEntry(Field.LONGITUDE, "Longitud").containsEntry(Field.WINDOW_START, "Ventana inicio")
                .containsEntry(Field.WINDOW_END, "Ventana fin")
                .containsEntry(Field.SERVICE_MINUTES, "Tiempo de servicio (min)")
                .containsEntry(Field.WEIGHT_KG, "Peso (kg)").containsEntry(Field.VOLUME_M3, "Volumen m3")
                .containsEntry(Field.ROUTE_KM, "Km ruta").containsEntry(Field.CAPACITY_KG, "Capacidad (ton)")
                .containsEntry(Field.DEPOT_LATITUDE, "Latitud origen")
                .containsEntry(Field.DEPOT_LONGITUDE, "Longitud origen");
    }

    @Test
    void readsStopsInSequenceWithCombinedColumnsTonnesAndADepotRow() {
        DrivinRouteFile file = csv("""
                Placa,Orden,Cliente,Coordenadas,Ventana,Servicio,Peso (ton),Capacidad (ton),Kilómetros
                ABC-101,0,CD Callao,"-12.027, -77.119",,,,"3,5",42
                ABC-101,2,Bodega B,"-12.05, -77.05",08:00-12:00,00:15,"0,2",,
                ABC-101,1,Bodega A,"-12.04, -77.06",9 a 13,10,"0,1",,
                XYZ-202,1,Bodega C,,,,,,
                """, null);

        assertThat(file.depotLatitude()).isEqualByComparingTo("-12.027");
        assertThat(file.depotLongitude()).isEqualByComparingTo("-77.119");
        assertThat(file.routes()).containsOnlyKeys("ABC-101", "XYZ-202");
        assertThat(file.routes().get("ABC-101").capacityKg()).isEqualByComparingTo("3500");
        assertThat(file.routes().get("ABC-101").reportedKm()).isEqualByComparingTo("42");

        List<StopRow> stops = file.stops();
        assertThat(stops).extracting(StopRow::customerName).containsExactly("Bodega A", "Bodega B", "Bodega C");
        StopRow first = stops.get(0);
        assertThat(first.windowStart()).isEqualTo(LocalTime.of(9, 0));
        assertThat(first.windowEnd()).isEqualTo(LocalTime.of(13, 0));
        assertThat(first.serviceMinutes()).isEqualTo(10);
        assertThat(first.weightKg()).isEqualByComparingTo("100");
        assertThat(stops.get(1).serviceMinutes()).isEqualTo(15);
        assertThat(stops.get(2).latitude()).isNull();
        assertThat(file.warnings()).isEmpty();
    }

    @Test
    void theOverrideWinsAndAnUnknownColumnIsRefused() {
        String text = """
                Camión,Viaje,Lat,Lng
                AAA-111,V1,-12.1,-77.0
                """;
        assertThat(csv(text, null).routes()).containsOnlyKeys("V1");
        assertThat(csv(text, Map.of(Field.ROUTE, "Camión")).routes()).containsOnlyKeys("AAA-111");
        assertThatThrownBy(() -> csv(text, Map.of(Field.ROUTE, "Nope"))).isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void aFileWithoutRouteOrVehicleIsRefused() {
        assertThatThrownBy(() -> csv("""
                Cliente,Latitud,Longitud
                Bodega,-12.1,-77.0
                """, null)).isInstanceOf(InvalidRequestException.class).hasMessageContaining("route");
    }

    @Test
    void theDemoExportReadsTheSameAsCsvAndXlsx() throws IOException {
        DrivinRouteFile fromCsv = DrivinRouteFileReader.read(
                Files.readAllBytes(SAMPLES.resolve("drivin-export-rutas.csv")), "drivin-export-rutas.csv", null);
        DrivinRouteFile fromXlsx = DrivinRouteFileReader.read(
                Files.readAllBytes(SAMPLES.resolve("drivin-export-rutas.xlsx")), "drivin-export-rutas.xlsx", null);

        assertThat(fromCsv.rowsRead()).isEqualTo(80);
        assertThat(fromCsv.routes()).hasSize(7);
        assertThat(fromCsv.stops()).hasSize(80);
        assertThat(fromCsv.stops().stream().filter(stop -> stop.latitude() == null)).hasSize(2);
        assertThat(fromXlsx.stops()).extracting(StopRow::customerCode)
                .containsExactlyElementsOf(fromCsv.stops().stream().map(StopRow::customerCode).toList());
        assertThat(fromXlsx.depotLatitude()).isEqualByComparingTo(new BigDecimal("-12.027"));
    }
}
