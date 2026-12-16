package com.ebim.tms.intelligence.application.delayrisk;

import static com.ebim.tms.intelligence.application.delayrisk.DelayRiskFixtures.CARRIER_GOOD;
import static com.ebim.tms.intelligence.application.delayrisk.DelayRiskFixtures.CARRIER_LATE;
import static com.ebim.tms.intelligence.application.delayrisk.DelayRiskFixtures.DAY;
import static com.ebim.tms.intelligence.application.delayrisk.DelayRiskFixtures.DEST_NORTH;
import static com.ebim.tms.intelligence.application.delayrisk.DelayRiskFixtures.DEST_SOUTH;
import static com.ebim.tms.intelligence.application.delayrisk.DelayRiskFixtures.ZONE;
import static com.ebim.tms.intelligence.application.delayrisk.DelayRiskFixtures.ZONE_NORTH;
import static com.ebim.tms.intelligence.application.delayrisk.DelayRiskFixtures.ZONE_SOUTH;
import static com.ebim.tms.intelligence.application.delayrisk.DelayRiskFixtures.pending;
import static com.ebim.tms.intelligence.application.delayrisk.DelayRiskFixtures.served;
import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.intelligence.application.delayrisk.DelayRiskPredictor.Factor;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskPredictor.Prediction;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskPredictor.Settings;
import com.ebim.tms.intelligence.domain.delayrisk.DelayRiskCalibration;
import com.ebim.tms.intelligence.domain.delayrisk.DelayRiskFeature;
import com.ebim.tms.intelligence.domain.delayrisk.DelayRiskModel;
import com.ebim.tms.intelligence.domain.delayrisk.RiskBand;
import com.ebim.tms.intelligence.domain.delayrisk.RiskProvenance;
import com.ebim.tms.planning.application.StopPunctualityService.PunctualityStop;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * ADR-036's model on synthetic histories: a carrier always late in a zone is predicted late there
 * and only there, the reasons name it, thin history falls back to the rule, and the calibration of
 * a held-out period says the same thing the model does.
 */
class DelayRiskModelTest {

    private static final Settings SETTINGS = Settings.defaults();
    private static final OffsetDateTime FITTED = OffsetDateTime.parse("2026-11-30T03:30:00Z");
    /** An ETA with an hour of margin before the window closes: the plan alone says "on time". */
    private static final OffsetDateTime AMPLE_ETA = DAY.atTime(11, 0).atOffset(ZONE);

    /**
     * 30 days, every day: the late carrier serves the north 3 times (late 9 of 10 times there) and the
     * south twice (on time); the good carrier serves both on time (late 1 time in 20).
     */
    static List<PunctualityStop> history(int days, long seed) {
        Random random = new Random(seed);
        List<PunctualityStop> stops = new ArrayList<>();
        for (int d = 0; d < days; d++) {
            LocalDate day = DAY.minusDays(1 + d);
            for (int i = 0; i < 3; i++) {
                stops.add(served(CARRIER_LATE, ZONE_NORTH, DEST_NORTH, day, random.nextDouble() < 0.9 ? 95 : 20));
            }
            for (int i = 0; i < 2; i++) {
                stops.add(served(CARRIER_LATE, ZONE_SOUTH, DEST_SOUTH, day, random.nextDouble() < 0.05 ? 80 : 15));
                stops.add(served(CARRIER_GOOD, ZONE_NORTH, DEST_NORTH, day, random.nextDouble() < 0.05 ? 80 : 15));
                stops.add(served(CARRIER_GOOD, ZONE_SOUTH, DEST_SOUTH, day, random.nextDouble() < 0.05 ? 80 : 15));
            }
        }
        return stops;
    }

    private static DelayRiskModel fit(List<PunctualityStop> stops) {
        return DelayRiskFitter.fit(stops, 8, FITTED, DAY.minusDays(120), DAY.minusDays(1));
    }

    private static Prediction predict(DelayRiskModel model, PunctualityStop stop) {
        DelayRiskModel.SegmentStats destination = model.destinations().get(stop.destinationId().toString());
        return DelayRiskPredictor.predict(model, StopFeatures.of(stop, 0L, 0, destination), 0, stop.carrierKey(),
                SETTINGS);
    }

    @Test
    @DisplayName("a carrier almost always late in a zone gets HIGH risk there, from history, with the zone as the reason")
    void carrierLateInZoneIsHighRisk() {
        DelayRiskModel model = fit(history(30, 7));

        Prediction prediction = predict(model, pending(CARRIER_LATE, ZONE_NORTH, DEST_NORTH, AMPLE_ETA));

        assertThat(prediction.provenance()).isEqualTo(RiskProvenance.HISTORY);
        assertThat(prediction.band()).isEqualTo(RiskBand.HIGH);
        assertThat(prediction.probability()).isGreaterThan(0.6);
        assertThat(prediction.sampleSize()).isEqualTo(model.sampleSize()).isEqualTo(30 * 9);
        assertThat(prediction.expectedDelayMinutes()).isPositive();
        Factor top = prediction.factors().get(0);
        assertThat(top.code()).isIn(DelayRiskFeature.CARRIER_ZONE, DelayRiskFeature.CARRIER,
                DelayRiskFeature.DESTINATION, DelayRiskFeature.LEG_SLOWNESS);
        assertThat(prediction.factors()).anySatisfy(factor -> {
            assertThat(factor.code()).isEqualTo(DelayRiskFeature.CARRIER_ZONE);
            assertThat(factor.lateRate()).isGreaterThan(0.75);
            assertThat(factor.sampleSize()).isEqualTo(90);
            assertThat(factor.label()).isEqualTo("Zone a1");
            assertThat(factor.secondaryLabel()).isEqualTo("Carrier c1");
        });
    }

    @Test
    @DisplayName("the same carrier elsewhere, and another carrier in the same zone, stay LOW")
    void otherCombinationsStayLow() {
        DelayRiskModel model = fit(history(30, 7));

        assertThat(predict(model, pending(CARRIER_LATE, ZONE_SOUTH, DEST_SOUTH, AMPLE_ETA)).band())
                .isEqualTo(RiskBand.LOW);
        assertThat(predict(model, pending(CARRIER_GOOD, ZONE_NORTH, DEST_NORTH, AMPLE_ETA)).probability())
                .isLessThan(predict(model, pending(CARRIER_LATE, ZONE_NORTH, DEST_NORTH, AMPLE_ETA)).probability());
        assertThat(predict(model, pending(CARRIER_GOOD, ZONE_SOUTH, DEST_SOUTH, AMPLE_ETA)).band())
                .isEqualTo(RiskBand.LOW);
    }

    @Test
    @DisplayName("legs into a destination that ran slower than planned are learned and named")
    void slowLegsAreLearned() {
        DelayRiskModel model = fit(history(30, 7));

        DelayRiskModel.SegmentStats north = model.destinations().get(DEST_NORTH.toString());
        DelayRiskModel.SegmentStats south = model.destinations().get(DEST_SOUTH.toString());
        assertThat(north.legs()).isEqualTo(150);
        assertThat(north.legRatio()).isGreaterThan(south.legRatio());
        assertThat(south.serviceMinutes()).isEqualTo(20.0);
    }

    @Test
    @DisplayName("with too little history the rule answers, graded by the projected slack, and says so")
    void sparseHistoryFallsBackToTheRule() {
        DelayRiskModel model = fit(history(1, 3));
        assertThat(model.sampleSize()).isLessThan(SETTINGS.minSamples());

        Prediction ample = predict(model, pending(CARRIER_LATE, ZONE_NORTH, DEST_NORTH, AMPLE_ETA));
        assertThat(ample.provenance()).isEqualTo(RiskProvenance.RULE);
        assertThat(ample.band()).isEqualTo(RiskBand.LOW);
        assertThat(ample.factors()).isEmpty();

        PunctualityStop projectedLate = pending(CARRIER_LATE, ZONE_NORTH, DEST_NORTH, DAY.atTime(12, 30).atOffset(ZONE));
        Prediction late = DelayRiskPredictor.predict(model, StopFeatures.of(projectedLate, 0L, 0, null), 30,
                projectedLate.carrierKey(), SETTINGS);
        assertThat(late.provenance()).isEqualTo(RiskProvenance.RULE);
        assertThat(late.band()).isEqualTo(RiskBand.HIGH);
        assertThat(late.expectedDelayMinutes()).isEqualTo(30);
        assertThat(late.factors()).extracting(Factor::code).containsExactly(DelayRiskFeature.PLAN_SLACK);
        assertThat(late.factors().get(0).minutes()).isEqualTo(-30);
    }

    @Test
    @DisplayName("no model at all is the rule too: running delay and an open incident raise it")
    void noModelIsTheRule() {
        PunctualityStop stop = pending(CARRIER_LATE, ZONE_NORTH, DEST_NORTH, DAY.atTime(11, 30).atOffset(ZONE));
        Prediction prediction = DelayRiskPredictor.predict(null, StopFeatures.of(stop, 25L, 1, null), 0,
                stop.carrierKey(), SETTINGS);

        // 11:30 + 25 min = 11:55: 5 min of slack (TIGHT, 0.55) plus an incident (+0.15).
        assertThat(prediction.provenance()).isEqualTo(RiskProvenance.RULE);
        assertThat(prediction.sampleSize()).isZero();
        assertThat(prediction.probability()).isEqualTo(0.70);
        assertThat(prediction.band()).isEqualTo(RiskBand.HIGH);
        assertThat(prediction.factors()).extracting(Factor::code).containsExactly(DelayRiskFeature.PLAN_SLACK,
                DelayRiskFeature.RUNNING_DELAY, DelayRiskFeature.OPEN_INCIDENTS);
    }

    @Test
    @DisplayName("a value seen once cannot explain itself: leave-one-out keeps a singleton near the base rate")
    void singletonsAreShrunk() {
        List<PunctualityStop> stops = new ArrayList<>(history(30, 7));
        java.util.UUID lonely = java.util.UUID.fromString("00000000-0000-4000-8000-0000000000d9");
        stops.add(served(CARRIER_GOOD, null, lonely, DAY.minusDays(3), 120));
        DelayRiskModel model = fit(stops);

        Prediction prediction = predict(model, pending(CARRIER_GOOD, null, lonely, AMPLE_ETA));
        assertThat(prediction.band()).isEqualTo(RiskBand.LOW);
        assertThat(prediction.factors()).extracting(Factor::code).doesNotContain(DelayRiskFeature.DESTINATION);
    }

    @Test
    @DisplayName("an outdated model version is not used")
    void outdatedModelIsIgnored() {
        DelayRiskModel model = fit(history(30, 7));
        DelayRiskModel old = new DelayRiskModel(0, model.fittedAt(), model.windowFrom(), model.windowTo(),
                model.sampleSize(), model.lateCount(), model.priorStrength(), model.lambda(), model.offset(),
                model.meanMinutesLate(), model.cells(), model.destinations(), model.carrierLateness());
        assertThat(DelayRiskPredictor.usable(old, SETTINGS)).isFalse();
    }

    @Test
    @DisplayName("held-out calibration: HIGH predictions were mostly late, LOW mostly on time, and it beats the base rate")
    void calibrationOnAHeldOutPeriod() {
        DelayRiskModel model = fit(history(30, 7));
        List<DelayRiskCalibration.Scored> scored = new ArrayList<>();
        for (PunctualityStop stop : history(10, 99)) {
            DelayRiskModel.SegmentStats destination = model.destinations().get(stop.destinationId().toString());
            double p = DelayRiskPredictor.probability(model, StopFeatures.ofServed(stop, destination), SETTINGS);
            scored.add(new DelayRiskCalibration.Scored(p, stop.actualArrivalAt().isAfter(stop.windowEndAt())));
        }

        DelayRiskCalibration.Summary summary = DelayRiskCalibration.of(scored, 0.30, 0.60);

        assertThat(summary.stops()).isEqualTo(90);
        DelayRiskCalibration.Bucket low = summary.bands().get(0);
        DelayRiskCalibration.Bucket high = summary.bands().get(2);
        assertThat(high.stops()).isEqualTo(30);
        assertThat(high.actualRate()).isGreaterThan(0.7);
        assertThat(low.actualRate()).isLessThan(0.15);
        assertThat(Math.abs(high.meanPredicted() - high.actualRate())).isLessThan(0.2);
        assertThat(summary.brierScore()).isLessThan(summary.baseRateBrier());
        assertThat(summary.bins()).hasSize(10);
        assertThat(summary.bins().stream().mapToInt(DelayRiskCalibration.Bucket::stops).sum()).isEqualTo(90);
    }

    @Test
    @DisplayName("calibration of nothing is empty, not a division by zero")
    void emptyCalibration() {
        DelayRiskCalibration.Summary summary = DelayRiskCalibration.of(List.of(), 0.3, 0.6);
        assertThat(summary.stops()).isZero();
        assertThat(summary.brierScore()).isNull();
        assertThat(summary.bands()).allSatisfy(band -> assertThat(band.actualRate()).isNull());
    }

    @Test
    @DisplayName("the fitted model survives its JSON round trip (what V84 stores)")
    void jsonRoundTrip() {
        DelayRiskModel model = fit(history(30, 7));
        ObjectMapper mapper = JsonMapper.builder().build();

        DelayRiskModel back = mapper.readValue(mapper.writeValueAsString(model), DelayRiskModel.class);

        assertThat(back).isEqualTo(model);
        PunctualityStop stop = pending(CARRIER_LATE, ZONE_NORTH, DEST_NORTH, AMPLE_ETA);
        assertThat(predict(back, stop).probability()).isEqualTo(predict(model, stop).probability());
    }

    @Test
    @DisplayName("the narrating model reads the factors without names")
    void factorTextHasNoNames() {
        DelayRiskModel model = fit(history(30, 7));
        Prediction prediction = predict(model, pending(CARRIER_LATE, ZONE_NORTH, DEST_NORTH, AMPLE_ETA));

        List<String> lines = prediction.factors().stream().map(DelayRiskFactorText::forModel).toList();

        assertThat(lines).isNotEmpty();
        assertThat(lines).noneMatch(line -> line.contains("Carrier c1") || line.contains("Zone a1"));
        assertThat(lines).anyMatch(line -> line.startsWith("CARRIER_ZONE: the trip's carrier in this zone (late in"));
    }
}
