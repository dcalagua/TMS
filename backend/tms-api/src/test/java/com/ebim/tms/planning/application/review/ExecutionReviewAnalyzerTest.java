package com.ebim.tms.planning.application.review;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.planning.application.review.ExecutionReviewAnalyzer.Finding;
import com.ebim.tms.planning.application.review.ExecutionReviewAnalyzer.GpsQuality;
import com.ebim.tms.planning.application.review.ExecutionReviewAnalyzer.Place;
import com.ebim.tms.planning.application.review.ExecutionReviewAnalyzer.Result;
import com.ebim.tms.planning.application.review.ExecutionReviewAnalyzer.StopFacts;
import com.ebim.tms.planning.application.review.ExecutionReviewAnalyzer.Thresholds;
import com.ebim.tms.planning.application.review.ExecutionReviewAnalyzer.TripFacts;
import com.ebim.tms.planning.domain.ExecutionFindingType;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.ReportedPosition;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** ADR-047: each rule of the execution review on a hand-built trip. */
class ExecutionReviewAnalyzerTest {

    private static final OffsetDateTime T0 = OffsetDateTime.of(2026, 12, 1, 8, 0, 0, 0, ZoneOffset.ofHours(-5));
    private static final UUID TRIP = UUID.randomUUID();
    private static final GeoPoint ORIGIN = point(-12.100000, -77.000000);
    private static final GeoPoint CUSTOMER_ONE = point(-12.050000, -77.040000);
    private static final GeoPoint CUSTOMER_TWO = point(-12.030000, -77.060000);
    private static final GeoPoint ROADSIDE = point(-12.080000, -77.020000);
    private static final Thresholds THRESHOLDS = Thresholds.defaults();

    @Test
    @DisplayName("a trip that ran to plan has no findings and complete GPS")
    void cleanTrip() {
        List<ReportedPosition> track = new ArrayList<>();
        track.addAll(drive(ORIGIN, CUSTOMER_ONE, T0, 30));
        track.addAll(still(CUSTOMER_ONE, T0.plusMinutes(31), 12));
        track.addAll(drive(CUSTOMER_ONE, CUSTOMER_TWO, T0.plusMinutes(44), 8));
        track.addAll(still(CUSTOMER_TWO, T0.plusMinutes(53), 10));
        TripFacts trip = trip(T0, T0, T0.plusMinutes(70),
                stop(1, CUSTOMER_ONE, 15, T0.plusMinutes(31), T0.plusMinutes(43), CUSTOMER_ONE),
                stop(2, CUSTOMER_TWO, 15, T0.plusMinutes(53), T0.plusMinutes(63), CUSTOMER_TWO));

        Result result = ExecutionReviewAnalyzer.analyze(trip, track, T0.plusHours(5), THRESHOLDS);

        assertThat(result.findings()).isEmpty();
        assertThat(result.coverage().quality()).isEqualTo(GpsQuality.COMPLETE);
    }

    @Test
    @DisplayName("a late departure, a long wait at the customer and «Llegué» far from the stored location")
    void scheduleFindings() {
        TripFacts trip = trip(T0, T0.plusMinutes(40), T0.plusHours(3),
                stop(1, CUSTOMER_ONE, 10, T0.plusMinutes(90), T0.plusMinutes(135), point(-12.060000, -77.040000)));

        Result result = ExecutionReviewAnalyzer.analyze(trip, List.of(), T0.plusHours(5), THRESHOLDS);

        assertThat(types(result)).containsExactlyInAnyOrder(ExecutionFindingType.DEPOT_DELAY,
                ExecutionFindingType.CUSTOMER_WAIT, ExecutionFindingType.LOCATION_MISMATCH);
        Finding late = only(result, ExecutionFindingType.DEPOT_DELAY);
        assertThat(late.durationMinutes()).isEqualByComparingTo("40.0");
        Finding wait = only(result, ExecutionFindingType.CUSTOMER_WAIT);
        assertThat(wait.expectedMinutes()).isEqualByComparingTo("10.0");
        assertThat(wait.actualMinutes()).isEqualByComparingTo("45.0");
        Finding mismatch = only(result, ExecutionFindingType.LOCATION_MISMATCH);
        assertThat(mismatch.distanceM()).isBetween(1000, 1200);
        assertThat(result.coverage().quality()).isEqualTo(GpsQuality.NONE);
    }

    @Test
    @DisplayName("an unplanned 25-minute stop by the road is a LONG_STOP; the same time at a customer is not")
    void longStopOnlyAwayFromThePlaces() {
        List<ReportedPosition> track = new ArrayList<>();
        track.addAll(drive(ORIGIN, ROADSIDE, T0, 15));
        track.addAll(still(ROADSIDE, T0.plusMinutes(16), 25));
        track.addAll(drive(ROADSIDE, CUSTOMER_ONE, T0.plusMinutes(42), 15));
        track.addAll(still(CUSTOMER_ONE, T0.plusMinutes(58), 25));
        TripFacts trip = trip(T0, T0, T0.plusMinutes(90),
                stop(1, CUSTOMER_ONE, 30, T0.plusMinutes(58), T0.plusMinutes(82), CUSTOMER_ONE));

        Result result = ExecutionReviewAnalyzer.analyze(trip, track, T0.plusHours(5), THRESHOLDS);

        assertThat(types(result)).containsExactly(ExecutionFindingType.LONG_STOP);
        Finding stop = only(result, ExecutionFindingType.LONG_STOP);
        assertThat(stop.durationMinutes()).isGreaterThanOrEqualTo(new BigDecimal("24.0"));
        assertThat(stop.latitude().doubleValue()).isCloseTo(-12.08, org.assertj.core.data.Offset.offset(0.001));
    }

    @Test
    @DisplayName("crawling at walking speed for 20 minutes away from the places is SLOW_MOVEMENT")
    void slowMovement() {
        List<ReportedPosition> track = new ArrayList<>();
        track.addAll(drive(ORIGIN, ROADSIDE, T0, 15));
        // 20 minutes at ~3 km/h: 50 m a minute, heading north.
        for (int minute = 1; minute <= 20; minute++) {
            track.add(position(ROADSIDE.latitude().doubleValue() + minute * 0.00045,
                    ROADSIDE.longitude().doubleValue(), T0.plusMinutes(15 + minute)));
        }
        track.addAll(drive(point(-12.071000, -77.020000), CUSTOMER_ONE, T0.plusMinutes(36), 10));
        TripFacts trip = trip(T0, T0, T0.plusMinutes(70),
                stop(1, CUSTOMER_ONE, 30, T0.plusMinutes(47), T0.plusMinutes(60), CUSTOMER_ONE));

        Result result = ExecutionReviewAnalyzer.analyze(trip, track, T0.plusHours(5), THRESHOLDS);

        assertThat(types(result)).containsExactly(ExecutionFindingType.SLOW_MOVEMENT);
        assertThat(only(result, ExecutionFindingType.SLOW_MOVEMENT).detail()).containsKey("averageSpeedKph");
    }

    @Test
    @DisplayName("stops reached in another order, and a customer the GPS visited with nobody pressing «Llegué»")
    void sequenceAndUnmarkedArrival() {
        List<ReportedPosition> track = new ArrayList<>();
        track.addAll(drive(ORIGIN, CUSTOMER_TWO, T0, 30));
        track.addAll(still(CUSTOMER_TWO, T0.plusMinutes(31), 8));
        track.addAll(drive(CUSTOMER_TWO, CUSTOMER_ONE, T0.plusMinutes(40), 10));
        track.addAll(still(CUSTOMER_ONE, T0.plusMinutes(51), 8));
        GeoPoint third = point(-12.000000, -77.100000);
        TripFacts trip = trip(T0, T0, T0.plusMinutes(70),
                stop(1, CUSTOMER_ONE, 15, T0.plusMinutes(51), T0.plusMinutes(59), CUSTOMER_ONE),
                stop(2, CUSTOMER_TWO, 15, T0.plusMinutes(31), T0.plusMinutes(39), CUSTOMER_TWO),
                // Planned as stop 3, never marked, but the vehicle was not there either: no finding.
                stop(3, third, 15, null, null, null));
        // A fourth stop at the second customer's door, never marked, the GPS was there for 8 minutes.
        TripFacts withUnmarked = new TripFacts(trip.tripId(), trip.plannedDepartureAt(), trip.actualDepartureAt(),
                trip.actualCompletionAt(), trip.origin(), List.of(trip.stops().get(0), trip.stops().get(1),
                        trip.stops().get(2), stop(4, point(-12.030100, -77.060100), 15, null, null, null)));

        Result result = ExecutionReviewAnalyzer.analyze(withUnmarked, track, T0.plusHours(5), THRESHOLDS);

        assertThat(types(result)).containsExactlyInAnyOrder(ExecutionFindingType.OUT_OF_SEQUENCE,
                ExecutionFindingType.ARRIVAL_NOT_MARKED);
        assertThat(only(result, ExecutionFindingType.OUT_OF_SEQUENCE).stopSequence()).isEqualTo(2);
        assertThat(only(result, ExecutionFindingType.ARRIVAL_NOT_MARKED).stopSequence()).isEqualTo(4);
    }

    @Test
    @DisplayName("on the road, a vehicle still parked when it last reported is an ongoing LONG_STOP")
    void ongoingStop() {
        List<ReportedPosition> track = new ArrayList<>();
        track.addAll(drive(ORIGIN, ROADSIDE, T0, 15));
        track.addAll(still(ROADSIDE, T0.plusMinutes(16), 10));
        TripFacts trip = trip(T0, T0, null, stop(1, CUSTOMER_ONE, 15, null, null, null));

        Result result = ExecutionReviewAnalyzer.analyze(trip, track, T0.plusMinutes(32), THRESHOLDS);

        Finding stop = only(result, ExecutionFindingType.LONG_STOP);
        assertThat(stop.detail()).containsEntry("ongoing", true);
        assertThat(stop.endedAt()).isEqualTo(T0.plusMinutes(32));
    }

    @Test
    @DisplayName("gaps in the track make the GPS PARTIAL")
    void partialCoverage() {
        List<ReportedPosition> track = new ArrayList<>(drive(ORIGIN, CUSTOMER_ONE, T0, 10));
        track.add(position(-12.050000, -77.040000, T0.plusMinutes(100)));
        TripFacts trip = trip(T0, T0, T0.plusMinutes(120), stop(1, CUSTOMER_ONE, 15, null, null, null));

        Result result = ExecutionReviewAnalyzer.analyze(trip, track, T0.plusHours(5), THRESHOLDS);

        assertThat(result.coverage().quality()).isEqualTo(GpsQuality.PARTIAL);
        assertThat(result.coverage().largestGapMinutes()).isGreaterThanOrEqualTo(80);
    }

    // -----------------------------------------------------------------------------------------

    private static TripFacts trip(OffsetDateTime planned, OffsetDateTime departed, OffsetDateTime completed,
            StopFacts... stops) {
        return new TripFacts(TRIP, planned, departed, completed, new Place(UUID.randomUUID(), "CD Lima", ORIGIN, 0),
                List.of(stops));
    }

    private static StopFacts stop(int sequence, GeoPoint where, Integer serviceMinutes, OffsetDateTime arrived,
            OffsetDateTime departed, GeoPoint arrivalPosition) {
        return new StopFacts(UUID.randomUUID(), sequence, new Place(UUID.randomUUID(), "Cliente " + sequence, where, 0),
                serviceMinutes, arrived, departed, arrived == null ? "PENDING" : "COMPLETED", arrivalPosition);
    }

    /** One position a minute along a straight line, {@code minutes} long, starting at {@code start}. */
    private static List<ReportedPosition> drive(GeoPoint from, GeoPoint to, OffsetDateTime start, int minutes) {
        List<ReportedPosition> track = new ArrayList<>();
        for (int minute = 0; minute <= minutes; minute++) {
            double f = (double) minute / minutes;
            track.add(position(from.latitude().doubleValue() + f * (to.latitude().doubleValue()
                    - from.latitude().doubleValue()), from.longitude().doubleValue() + f * (to.longitude().doubleValue()
                    - from.longitude().doubleValue()), start.plusMinutes(minute)));
        }
        return track;
    }

    private static List<ReportedPosition> still(GeoPoint where, OffsetDateTime start, int minutes) {
        List<ReportedPosition> track = new ArrayList<>();
        for (int minute = 0; minute <= minutes; minute++) {
            track.add(position(where.latitude().doubleValue() + (minute % 2) * 0.00005, where.longitude().doubleValue(),
                    start.plusMinutes(minute)));
        }
        return track;
    }

    private static ReportedPosition position(double latitude, double longitude, OffsetDateTime at) {
        return new ReportedPosition(TRIP, at, BigDecimal.valueOf(latitude), BigDecimal.valueOf(longitude), null, null,
                "carrier-app");
    }

    private static GeoPoint point(double latitude, double longitude) {
        return GeoPoint.of(BigDecimal.valueOf(latitude), BigDecimal.valueOf(longitude));
    }

    private static List<ExecutionFindingType> types(Result result) {
        return result.findings().stream().map(Finding::type).toList();
    }

    private static Finding only(Result result, ExecutionFindingType type) {
        List<Finding> found = result.findings().stream().filter(finding -> finding.type() == type).toList();
        assertThat(found).hasSize(1);
        return found.get(0);
    }
}
