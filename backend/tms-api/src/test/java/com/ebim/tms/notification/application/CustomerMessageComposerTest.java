package com.ebim.tms.notification.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CustomerMessageComposerTest {

    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 1);

    @Test
    @DisplayName("the arrival is told in the company's zone, as today / tomorrow / a date, and never invented")
    void etaInWords() {
        OffsetDateTime from = OffsetDateTime.of(2026, 12, 1, 19, 0, 0, 0, ZoneOffset.UTC);
        assertThat(CustomerMessageComposer.eta(from, from.plusHours(1), null, LIMA, TODAY))
                .isEqualTo("hoy entre las 14:00 y las 15:00");
        assertThat(CustomerMessageComposer.eta(from.plusDays(1), from.plusDays(1).plusHours(1), null, LIMA, TODAY))
                .isEqualTo("mañana entre las 14:00 y las 15:00");
        assertThat(CustomerMessageComposer.eta(null, null, from.plusDays(3).plusMinutes(30), LIMA, TODAY))
                .isEqualTo("el 04/12 hacia las 14:30");
        assertThat(CustomerMessageComposer.eta(null, null, null, LIMA, TODAY)).isEqualTo("durante el día");
    }

    @Test
    @DisplayName("«Hola María», with the company, the masked plate and a carrier fallback")
    void values() {
        Map<String, String> values = CustomerMessageComposer.values(new CustomerMessageComposer.Facts(
                CustomerMessageComposer.firstName("María Fernanda Quispe"), "Tiendas SAC", "TO-1", null,
                "Distribuidora Andina", "Tienda Miraflores", null, "•••-123", null, null, null), LIMA, TODAY);
        assertThat(values).containsEntry("cliente", "María")
                .containsEntry("referencia", "TO-1")
                .containsEntry("transportista", "nuestro transportista")
                .containsEntry("placa", "•••-123")
                .containsEntry("eta", "durante el día")
                .containsEntry("enlace", null);
        assertThat(CustomerMessageComposer.values(new CustomerMessageComposer.Facts(null, null, "TO-2", "PED-9",
                "X", "Bodega Norte", "Rápidos", null, null, null, null), LIMA, TODAY))
                .containsEntry("cliente", "Bodega Norte").containsEntry("referencia", "PED-9");
    }

    @Test
    @DisplayName("an ETA change is news only past the policy's threshold, either way")
    void etaThreshold() {
        OffsetDateTime promised = OffsetDateTime.of(2026, 12, 1, 14, 0, 0, 0, ZoneOffset.ofHours(-5));
        assertThat(CustomerNotificationRecorder.movedEnough(promised, promised.plusMinutes(29), 30)).isFalse();
        assertThat(CustomerNotificationRecorder.movedEnough(promised, promised.plusMinutes(30), 30)).isTrue();
        assertThat(CustomerNotificationRecorder.movedEnough(promised, promised.minusMinutes(45), 30)).isTrue();
    }

    @Test
    @DisplayName("retries double from the base delay, are capped, and stop at max attempts")
    void backoff() {
        Duration base = Duration.ofMinutes(1);
        Duration cap = Duration.ofMinutes(30);
        assertThat(CustomerNotificationQueue.backoff(1, 5, base, cap)).contains(Duration.ofMinutes(1));
        assertThat(CustomerNotificationQueue.backoff(2, 5, base, cap)).contains(Duration.ofMinutes(2));
        assertThat(CustomerNotificationQueue.backoff(4, 5, base, cap)).contains(Duration.ofMinutes(8));
        assertThat(CustomerNotificationQueue.backoff(5, 5, base, cap)).isEmpty();
        assertThat(CustomerNotificationQueue.backoff(9, 20, base, cap)).contains(cap);
    }
}
