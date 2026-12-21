package com.ebim.tms.planning.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.planning.application.DriverScorecardCalculator.CodFacts;
import com.ebim.tms.planning.application.DriverScorecardCalculator.DriverIdentity;
import com.ebim.tms.planning.application.DriverScorecardCalculator.TripFacts;
import com.ebim.tms.planning.application.DriverScorecardView.CarrierRollup;
import com.ebim.tms.planning.application.DriverScorecardView.DriverRow;
import com.ebim.tms.planning.application.DriverScorecardView.FailureReasonCount;
import com.ebim.tms.planning.domain.TripExceptionType;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The driver scorecard's arithmetic (ADR-041 section 2) on fixtures: rates, km, survey, COD, score, rank. */
class DriverScorecardCalculatorTest {

    private static final UUID CARRIER = UUID.fromString("00000000-0000-4000-8000-0000000000ca");
    private static final UUID ANA = UUID.fromString("00000000-0000-4000-8000-0000000000a1");
    private static final UUID BETO = UUID.fromString("00000000-0000-4000-8000-0000000000b2");
    private static final UUID CARLOS = UUID.fromString("00000000-0000-4000-8000-0000000000c3");

    private static final Map<UUID, DriverIdentity> IDENTITIES = Map.of(
            ANA, new DriverIdentity("CH-1", "Ana Torres", CARRIER),
            BETO, new DriverIdentity("CH-2", "Beto Ruiz", CARRIER),
            CARLOS, new DriverIdentity("CH-3", "Carlos Díaz", null));

    @Test
    @DisplayName("sums trips per driver and derives every rate from the sums")
    void ratesFromFixtures() {
        List<TripFacts> trips = List.of(
                // Ana, trip 1: 10 stops, 8 measured, 7 on time, 6 in window; 10 deliveries (8 ok, 1 partial,
                // 1 failed); 9 handovers, 9 with photo, 8 with signature, 8 complete; load check with 2 lines.
                trip(ANA, 10, 8, 7, 6, 10, 8, 1, 1, 0, 9, 9, 8, 8, true, 2, List.of(5, 4), "100.0", "110.0"),
                // Ana, trip 2: everything perfect, one not attempted, no load check, no positions.
                trip(ANA, 5, 5, 5, 5, 5, 4, 0, 0, 1, 4, 4, 4, 4, null, 0, List.of(5), "50.0", null),
                // Beto: nothing measured but deliveries.
                trip(BETO, 3, 0, 0, 0, 3, 1, 0, 2, 0, 1, 0, 0, 0, false, 0, List.of(), null, null));
        Map<UUID, List<FailureReasonCount>> reasons = Map.of(BETO,
                List.of(new FailureReasonCount(TripExceptionType.CUSTOMER_CLOSED, 2)));
        List<CodFacts> cod = List.of(new CodFacts(ANA, "PEN", 9, new BigDecimal("1000.00"), new BigDecimal("990.00")));

        List<DriverRow> rows = DriverScorecardCalculator.drivers(trips, IDENTITIES, Map.of(CARRIER, "Transportes SA"),
                reasons, cod);

        DriverRow ana = row(rows, ANA);
        assertThat(ana.trips()).isEqualTo(2);
        assertThat(ana.stops()).isEqualTo(15);
        assertThat(ana.arrivalsMeasured()).isEqualTo(13);
        assertThat(ana.onTimePercent()).isEqualByComparingTo("92.3");     // 12 / 13
        assertThat(ana.inWindowPercent()).isEqualByComparingTo("84.6");   // 11 / 13
        assertThat(ana.deliverySuccessPercent()).isEqualByComparingTo("85.7"); // 12 / (15 - 1)
        assertThat(ana.podCompletePercent()).isEqualByComparingTo("92.3"); // 12 / 13
        assertThat(ana.loadChecks()).isEqualTo(1);
        assertThat(ana.loadChecksWithDiscrepancy()).isEqualTo(1);
        assertThat(ana.loadDiscrepancyLines()).isEqualTo(2);
        assertThat(ana.surveys()).isEqualTo(3);
        assertThat(ana.surveyAverage()).isEqualByComparingTo("4.67");
        // Only the trip measured both ways counts for km.
        assertThat(ana.kmTripsMeasured()).isEqualTo(1);
        assertThat(ana.plannedKm()).isEqualByComparingTo("100.0");
        assertThat(ana.drivenKm()).isEqualByComparingTo("110.0");
        assertThat(ana.kmDeviationPercent()).isEqualByComparingTo("10.0");
        assertThat(ana.cod()).singleElement().satisfies(figure -> {
            assertThat(figure.currency()).isEqualTo("PEN");
            assertThat(figure.difference()).isEqualByComparingTo("-10.00");
        });
        assertThat(ana.carrierName()).isEqualTo("Transportes SA");

        DriverRow beto = row(rows, BETO);
        assertThat(beto.onTimePercent()).as("nothing measured is null, never 0 %").isNull();
        assertThat(beto.inWindowPercent()).isNull();
        assertThat(beto.surveyAverage()).isNull();
        assertThat(beto.deliverySuccessPercent()).isEqualByComparingTo("33.3");
        assertThat(beto.podCompletePercent()).isEqualByComparingTo("0.0");
        assertThat(beto.failureReasons()).extracting(FailureReasonCount::reason)
                .containsExactly(TripExceptionType.CUSTOMER_CLOSED);
        assertThat(beto.cod()).isEmpty();
        assertThat(beto.loadChecks()).isEqualTo(1);
        assertThat(beto.loadChecksWithDiscrepancy()).isZero();
    }

    @Test
    @DisplayName("the score is the mean of the rates that exist; ranking is by score, unscored drivers last")
    void scoreAndRank() {
        List<TripFacts> trips = List.of(
                trip(ANA, 4, 4, 4, 4, 4, 4, 0, 0, 0, 4, 4, 4, 4, null, 0, List.of(5), null, null),
                trip(BETO, 4, 4, 2, 2, 4, 2, 0, 2, 0, 2, 2, 1, 1, null, 0, List.of(3), null, null),
                trip(CARLOS, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, null, 0, List.of(), null, null));

        List<DriverRow> rows = DriverScorecardCalculator.drivers(trips, IDENTITIES, Map.of(), Map.of(), null);

        assertThat(rows).extracting(DriverRow::driverId).containsExactly(ANA, BETO, CARLOS);
        assertThat(rows).extracting(DriverRow::rank).containsExactly(1, 2, null);
        assertThat(row(rows, ANA).score()).isEqualByComparingTo("100.0");
        // Beto: on time 50, in window 50, success 50, POD 50, survey 3 -> 60: mean 52.0
        assertThat(row(rows, BETO).score()).isEqualByComparingTo("52.0");
        assertThat(row(rows, CARLOS).score()).isNull();
        assertThat(row(rows, ANA).cod()).as("COD hidden from a caller without the permission").isNull();
    }

    @Test
    @DisplayName("the carrier roll-up recomputes rates from summed counts, never an average of averages")
    void carrierRollup() {
        List<TripFacts> trips = List.of(
                trip(ANA, 10, 10, 10, 10, 10, 10, 0, 0, 0, 10, 10, 10, 10, null, 0, List.of(5, 5), null, null),
                trip(BETO, 2, 2, 0, 0, 2, 0, 0, 2, 0, 0, 0, 0, 0, null, 0, List.of(1), null, null),
                trip(CARLOS, 1, 1, 1, 1, 1, 1, 0, 0, 0, 1, 1, 1, 1, null, 0, List.of(), null, null));
        List<DriverRow> rows = DriverScorecardCalculator.drivers(trips, IDENTITIES, Map.of(CARRIER, "Transportes SA"),
                Map.of(), null);

        List<CarrierRollup> rollups = DriverScorecardCalculator.carriers(rows);

        CarrierRollup carrier = rollups.stream().filter(rollup -> CARRIER.equals(rollup.carrierId())).findFirst()
                .orElseThrow();
        assertThat(carrier.drivers()).isEqualTo(2);
        assertThat(carrier.onTimePercent()).isEqualByComparingTo("83.3"); // 10 / 12, not (100 + 0) / 2
        assertThat(carrier.surveyAverage()).isEqualByComparingTo("3.67"); // (5 + 5 + 1) / 3
        CarrierRollup own = rollups.stream().filter(rollup -> rollup.carrierId() == null).findFirst().orElseThrow();
        assertThat(own.drivers()).isEqualTo(1);
        assertThat(own.onTimePercent()).isEqualByComparingTo("100.0");
    }

    @Test
    @DisplayName("km deviation and survey average are null without data")
    void nullsWithoutData() {
        assertThat(DriverScorecardCalculator.deviation(null, BigDecimal.ONE)).isNull();
        assertThat(DriverScorecardCalculator.deviation(BigDecimal.ZERO, BigDecimal.ONE)).isNull();
        assertThat(DriverScorecardCalculator.average(List.of())).isNull();
        assertThat(DriverScorecardCalculator.score(null, null, null, null, null)).isNull();
    }

    private static DriverRow row(List<DriverRow> rows, UUID driver) {
        return rows.stream().filter(row -> row.driverId().equals(driver)).findFirst().orElseThrow();
    }

    @SuppressWarnings("java:S107")
    private static TripFacts trip(UUID driver, long stops, long measured, long onTime, long inWindow, long deliveries,
            long delivered, long partial, long failed, long notAttempted, long handovers, long withPhoto,
            long withSignature, long complete, Boolean loadCheck, long loadLines, List<Integer> ratings, String planned,
            String driven) {
        return new TripFacts(UUID.randomUUID(), driver, IDENTITIES.get(driver).carrierId(), stops, measured, onTime,
                inWindow, deliveries, delivered, partial, failed, notAttempted, handovers, withPhoto, withSignature,
                complete, loadCheck, loadLines, ratings, planned == null ? null : new BigDecimal(planned),
                driven == null ? null : new BigDecimal(driven));
    }
}
