package com.ebim.tms.tracking.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.tracking.application.port.GpsProviderClient.Fix;
import com.ebim.tms.tracking.domain.GpsDeviceMatcher;
import com.ebim.tms.tracking.domain.GpsWebhookSignature;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/** The generic GPS webhook's signature, document and field mapping, and the device auto-match (V85). */
class GpsWebhookPayloadTest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    private static byte[] bytes(String body) {
        return body.getBytes(StandardCharsets.UTF_8);
    }

    // --- signature ---------------------------------------------------------------------------------

    @Test
    @DisplayName("a signature over '<t>.<body>' verifies; a changed body, another secret or an old t does not")
    void signature() {
        String secret = GpsWebhookSignature.newSecret();
        byte[] body = bytes("{\"positions\":[]}");
        long now = 1_796_050_800L;
        String header = GpsWebhookSignature.header(secret, now, body);

        assertThat(secret).startsWith("tmsg_").hasSize(48);
        assertThat(GpsWebhookSignature.verify(secret, header, body, now + 10, 300)).isTrue();
        assertThat(GpsWebhookSignature.verify(secret, header, bytes("{\"positions\":[{}]}"), now, 300)).isFalse();
        assertThat(GpsWebhookSignature.verify(GpsWebhookSignature.newSecret(), header, body, now, 300)).isFalse();
        assertThat(GpsWebhookSignature.verify(secret, header, body, now + 301, 300)).as("replay window").isFalse();
        assertThat(GpsWebhookSignature.verify(secret, null, body, now, 300)).isFalse();
        assertThat(GpsWebhookSignature.verify(secret, "t=abc,v1=00", body, now, 300)).isFalse();
        assertThat(GpsWebhookSignature.verify(secret, "v1=" + GpsWebhookSignature.sign(secret, now, body), body, now, 300))
                .as("no timestamp").isFalse();
    }

    // --- the normalised document -------------------------------------------------------------------

    @Test
    @DisplayName("reads TMS's normalised document, a bare array and a single object")
    void normalisedShapes() {
        String one = "{\"deviceId\":\"IMEI-1\",\"recordedAt\":\"2026-11-30T10:15:00-05:00\",\"latitude\":-12.05,"
                + "\"longitude\":-77.04,\"speedKph\":40,\"headingDegrees\":90}";
        for (String body : List.of("{\"positions\":[" + one + "]}", "[" + one + "]", one)) {
            GpsFieldMapping.Parsed parsed = GpsFieldMapping.NORMALISED.parse(bytes(body), JSON, 500);
            assertThat(parsed.items()).isEqualTo(1);
            assertThat(parsed.errors()).isEmpty();
            Fix fix = parsed.fixes().getFirst();
            assertThat(fix.externalDeviceId()).isEqualTo("IMEI-1");
            assertThat(fix.recordedAt()).isEqualTo(OffsetDateTime.parse("2026-11-30T15:15:00Z"));
            assertThat(fix.speedKph()).isEqualByComparingTo("40");
        }
    }

    @Test
    @DisplayName("an unreadable item is reported at its index and the rest still go through")
    void itemErrors() {
        GpsFieldMapping.Parsed parsed = GpsFieldMapping.NORMALISED.parse(bytes("""
                {"positions":[
                  {"deviceId":"A","recordedAt":"2026-11-30T15:00:00Z","latitude":-12,"longitude":-77},
                  {"deviceId":"B","recordedAt":"ayer","latitude":-12,"longitude":-77},
                  {"recordedAt":"2026-11-30T15:00:00Z","latitude":-12,"longitude":-77}]}
                """), JSON, 500);
        assertThat(parsed.fixes()).hasSize(1);
        assertThat(parsed.itemIndexes()).containsExactly(0);
        assertThat(parsed.errors()).extracting(GpsRelayResult.ItemError::index).containsExactly(1, 2);
    }

    @Test
    @DisplayName("refuses a body that is not JSON or carries too many positions")
    void refusesBadBodies() {
        assertThatThrownBy(() -> GpsFieldMapping.NORMALISED.parse(bytes("not json"), JSON, 500))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> GpsFieldMapping.NORMALISED.parse(bytes("[{},{},{}]"), JSON, 2))
                .isInstanceOf(InvalidRequestException.class).hasMessageContaining("At most 2");
    }

    // --- a vendor's own document through a mapping ---------------------------------------------------

    @Test
    @DisplayName("a mapping reads a vendor's nested document: dotted paths, epoch millis, knots")
    void vendorDocumentThroughAMapping() {
        GpsFieldMapping mapping = GpsFieldMapping.of(Map.of(
                "itemsPath", "data.events",
                "deviceId", "unit.imei",
                "latitude", "gps.lat",
                "longitude", "gps.lng",
                "recordedAt", "ts",
                "speedKph", "gps.speed",
                "headingDegrees", "gps.course",
                "timeFormat", "EPOCH_MILLIS",
                "speedUnit", "KNOTS"));
        GpsFieldMapping.Parsed parsed = mapping.parse(bytes("""
                {"data":{"events":[{"unit":{"imei":"356307042441013","plate":"ABC-123"},"ts":1796050800000,
                  "gps":{"lat":"-12.0464","lng":-77.0428,"speed":10,"course":359}}]}}
                """), JSON, 500);
        Fix fix = parsed.fixes().getFirst();
        assertThat(fix.externalDeviceId()).isEqualTo("356307042441013");
        assertThat(fix.latitude()).isEqualByComparingTo("-12.0464");
        assertThat(fix.recordedAt().toInstant().getEpochSecond()).isEqualTo(1_796_050_800L);
        assertThat(fix.speedKph()).isEqualByComparingTo("18.52");
        assertThat(fix.headingDegrees()).isEqualByComparingTo("359");
        // Stored and read back, the mapping is the same.
        assertThat(GpsFieldMapping.fromJson(JSON.writeValueAsString(mapping.toMap()), JSON)).isEqualTo(mapping);
    }

    @Test
    @DisplayName("a mapping is validated: no unknown keys, no expressions, known units only")
    void mappingValidation() {
        assertThatThrownBy(() -> GpsFieldMapping.of(Map.of("lat", "gps.lat"))).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> GpsFieldMapping.of(Map.of("latitude", "$..lat[?(@>0)]")))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> GpsFieldMapping.of(Map.of("speedUnit", "FURLONGS")))
                .isInstanceOf(InvalidRequestException.class);
        assertThat(GpsFieldMapping.of(Map.of())).isEqualTo(GpsFieldMapping.NORMALISED);
    }

    @Test
    @DisplayName("headings are folded into [0, 360)")
    void headingNormalisation() {
        assertThat(GpsPositionRelay.heading(new BigDecimal("360"))).isEqualByComparingTo("0");
        assertThat(GpsPositionRelay.heading(new BigDecimal("-90"))).isEqualByComparingTo("270");
        assertThat(GpsPositionRelay.heading(new BigDecimal("45.5"))).isEqualByComparingTo("45.5");
    }

    // --- auto-match -------------------------------------------------------------------------------

    @Test
    @DisplayName("auto-match: the vendor's plate, then the plate inside the device name, then the code; never a guess")
    void autoMatch() {
        UUID truck = UUID.randomUUID();
        UUID van = UUID.randomUUID();
        List<GpsDeviceMatcher.Candidate> fleet = List.of(
                new GpsDeviceMatcher.Candidate(truck, "TR-01", "ABC-123"),
                new GpsDeviceMatcher.Candidate(van, "VAN-7", "XYZ-987"));

        assertThat(GpsDeviceMatcher.suggest("Unidad 4", "abc 123", fleet)).isEqualTo(truck);
        assertThat(GpsDeviceMatcher.suggest("XYZ987 - Hino", null, fleet)).isEqualTo(van);
        assertThat(GpsDeviceMatcher.suggest("tr-01", null, fleet)).isEqualTo(truck);
        assertThat(GpsDeviceMatcher.suggest("Camión sin nombre", null, fleet)).isNull();
        List<GpsDeviceMatcher.Candidate> twins = List.of(
                new GpsDeviceMatcher.Candidate(truck, "A", "ABC-123"), new GpsDeviceMatcher.Candidate(van, "B", "ABC123"));
        assertThat(GpsDeviceMatcher.suggest(null, "ABC-123", twins)).as("ambiguous").isNull();
    }
}
