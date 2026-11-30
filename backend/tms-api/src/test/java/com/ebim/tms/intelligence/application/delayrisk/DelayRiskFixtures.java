package com.ebim.tms.intelligence.application.delayrisk;

import com.ebim.tms.planning.application.StopPunctualityService.PunctualityStop;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/** Synthetic stops for the delay-risk tests: one builder, every field explicit where it matters. */
final class DelayRiskFixtures {

    static final ZoneOffset ZONE = ZoneOffset.ofHours(-5);
    static final LocalDate DAY = LocalDate.of(2026, 11, 2);
    static final LocalTime WINDOW_END = LocalTime.of(12, 0);

    static final UUID ZONE_NORTH = UUID.fromString("00000000-0000-4000-8000-0000000000a1");
    static final UUID ZONE_SOUTH = UUID.fromString("00000000-0000-4000-8000-0000000000a2");
    static final UUID DEST_NORTH = UUID.fromString("00000000-0000-4000-8000-0000000000d1");
    static final UUID DEST_SOUTH = UUID.fromString("00000000-0000-4000-8000-0000000000d2");
    static final String CARRIER_LATE = "00000000-0000-4000-8000-0000000000c1";
    static final String CARRIER_GOOD = "00000000-0000-4000-8000-0000000000c2";

    private DelayRiskFixtures() {
    }

    /**
     * A served stop on {@code day}: planned to leave the previous stop at 10:00 and arrive at 11:00
     * (window closes 12:00); it actually left on time and arrived {@code minutesAfterEta} after 11:00.
     */
    static PunctualityStop served(String carrier, UUID zone, UUID destination, LocalDate day, int minutesAfterEta) {
        OffsetDateTime previous = day.atTime(10, 0).atOffset(ZONE);
        OffsetDateTime eta = day.atTime(11, 0).atOffset(ZONE);
        OffsetDateTime actual = eta.plusMinutes(minutesAfterEta);
        return stop(carrier, zone, destination, day, "COMPLETED", eta, previous, previous, actual,
                actual.plusMinutes(20), 0);
    }

    /** A stop still ahead: ETA {@code eta} (window closes 12:00), previous departure planned 1 h before. */
    static PunctualityStop pending(String carrier, UUID zone, UUID destination, OffsetDateTime eta) {
        return stop(carrier, zone, destination, DAY, "PENDING", eta, eta.minusHours(1), null, null, null, 0);
    }

    static PunctualityStop stop(String carrier, UUID zone, UUID destination, LocalDate day, String status,
            OffsetDateTime eta, OffsetDateTime previousPlanned, OffsetDateTime previousActual,
            OffsetDateTime actualArrival, OffsetDateTime actualDeparture, int incidents) {
        return new PunctualityStop(UUID.randomUUID(), "SH-1", "IN_TRANSIT", day, carrier,
                carrier == null ? null : "Carrier " + carrier.substring(carrier.length() - 2), null, null, null, null,
                zone, zone == null ? null : "Zone " + zone.toString().substring(34), destination, "D-01", "Bodega",
                UUID.randomUUID(), 1, status, LocalTime.of(8, 0), WINDOW_END,
                day.atTime(WINDOW_END).atOffset(ZONE), eta, eta == null ? null : eta.plusMinutes(15), actualArrival,
                actualDeparture, previousPlanned, previousActual, previousPlanned, previousActual, incidents);
    }
}
