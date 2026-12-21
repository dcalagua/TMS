package com.ebim.tms.intelligence.application.delayrisk;

import static com.ebim.tms.intelligence.application.delayrisk.DelayRiskFixtures.CARRIER_LATE;
import static com.ebim.tms.intelligence.application.delayrisk.DelayRiskFixtures.DAY;
import static com.ebim.tms.intelligence.application.delayrisk.DelayRiskFixtures.DEST_NORTH;
import static com.ebim.tms.intelligence.application.delayrisk.DelayRiskFixtures.ZONE;
import static com.ebim.tms.intelligence.application.delayrisk.DelayRiskFixtures.ZONE_NORTH;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ebim.tms.intelligence.application.delayrisk.DelayRiskViews.StopRisk;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskViews.TripRisk;
import com.ebim.tms.intelligence.application.port.DelayRiskModelStore;
import com.ebim.tms.intelligence.domain.delayrisk.DelayRiskModel;
import com.ebim.tms.intelligence.domain.delayrisk.RiskBand;
import com.ebim.tms.intelligence.domain.delayrisk.RiskProvenance;
import com.ebim.tms.planning.application.LiveFleetService;
import com.ebim.tms.planning.application.LiveFleetView;
import com.ebim.tms.planning.application.LiveFleetView.EtaBasis;
import com.ebim.tms.planning.application.StopPunctualityService;
import com.ebim.tms.planning.application.StopPunctualityService.PunctualityStop;
import com.ebim.tms.planning.domain.EtaSource;
import com.ebim.tms.planning.domain.LiveFleetAssessment.MarkerState;
import com.ebim.tms.planning.domain.LiveFleetAssessment.ScheduleState;
import com.ebim.tms.planning.domain.LiveFleetAssessment.Signal;
import com.ebim.tms.planning.domain.StopExecutionStatus;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * How a trip is scored stop by stop (ADR-036): the running delay, the projection that carries what
 * each upstream stop adds, the live estimate when the map has one, and the trip's worst stop.
 */
class DelayRiskServiceTest {

    private static final OffsetDateTime NOW = DAY.atTime(10, 30).atOffset(ZONE);
    private static final DelayRiskService SERVICE = new DelayRiskService(null, null, null,
            DelayRiskProperties.defaults(), null, null, null);

    private static PunctualityStop stop(UUID trip, int sequence, String status, OffsetDateTime eta,
            OffsetDateTime previousPlanned, OffsetDateTime actualArrival, OffsetDateTime actualDeparture,
            OffsetDateTime tripPlanned, OffsetDateTime tripActual) {
        return new PunctualityStop(trip, "SH-7", "IN_TRANSIT", DAY, CARRIER_LATE, "Transportes", null, null, null,
                null, ZONE_NORTH, "Norte", DEST_NORTH, "D-" + sequence, "Bodega " + sequence, UUID.randomUUID(),
                sequence, status, null, DelayRiskFixtures.WINDOW_END, DAY.atTime(12, 0).atOffset(ZONE), eta,
                eta.plusMinutes(10), actualArrival, actualDeparture, previousPlanned, null, tripPlanned, tripActual, 0);
    }

    @Test
    @DisplayName("running delay: the last stop left against its plan, else the origin departure, else the clock")
    void runningDelay() {
        UUID trip = UUID.randomUUID();
        OffsetDateTime planned = DAY.atTime(9, 0).atOffset(ZONE);
        PunctualityStop done = stop(trip, 1, "COMPLETED", DAY.atTime(9, 30).atOffset(ZONE), planned,
                DAY.atTime(9, 50).atOffset(ZONE), DAY.atTime(10, 5).atOffset(ZONE), planned, planned.plusMinutes(5));
        PunctualityStop next = stop(trip, 2, "PENDING", DAY.atTime(11, 0).atOffset(ZONE),
                DAY.atTime(9, 40).atOffset(ZONE), null, null, planned, planned.plusMinutes(5));

        // Left stop 1 at 10:05 against a stamped 9:40: 25 minutes behind.
        assertThat(DelayRiskService.runningDelay(List.of(done, next), NOW)).isEqualTo(25);
        // Nothing served yet: the origin departure, 5 minutes late.
        assertThat(DelayRiskService.runningDelay(List.of(next), NOW)).isEqualTo(5);
        // Not gone yet at 10:30 for a 9:00 departure: already 90 minutes behind.
        PunctualityStop notGone = stop(trip, 1, "PENDING", DAY.atTime(11, 0).atOffset(ZONE), planned, null, null,
                planned, null);
        assertThat(DelayRiskService.runningDelay(List.of(notGone), NOW)).isEqualTo(90);
    }

    @Test
    @DisplayName("without a model the rule scores each pending stop; the trip takes its worst stop")
    void scoresTheTripByItsWorstStop() {
        UUID trip = UUID.randomUUID();
        OffsetDateTime planned = DAY.atTime(9, 0).atOffset(ZONE);
        PunctualityStop done = stop(trip, 1, "COMPLETED", DAY.atTime(9, 30).atOffset(ZONE), planned,
                DAY.atTime(9, 50).atOffset(ZONE), DAY.atTime(10, 5).atOffset(ZONE), planned, planned);
        PunctualityStop early = stop(trip, 2, "PENDING", DAY.atTime(10, 30).atOffset(ZONE),
                DAY.atTime(9, 40).atOffset(ZONE), null, null, planned, planned);
        PunctualityStop tight = stop(trip, 3, "PENDING", DAY.atTime(11, 45).atOffset(ZONE),
                DAY.atTime(10, 40).atOffset(ZONE), null, null, planned, planned);

        TripRisk risk = SERVICE.scoreTrip(List.of(tight, done, early), null, DelayRiskPredictor.Settings.defaults(),
                null, NOW);

        assertThat(risk.runningDelayMinutes()).isEqualTo(25);
        assertThat(risk.liveEstimate()).isFalse();
        assertThat(risk.stops()).extracting(StopRisk::sequence).containsExactly(1, 2, 3);
        assertThat(risk.stops().get(0).probability()).isNull();
        // Stop 3: 11:45 + 25 = 12:10, ten minutes past a 12:00 window.
        StopRisk last = risk.stops().get(2);
        assertThat(last.band()).isEqualTo(RiskBand.HIGH);
        assertThat(last.provenance()).isEqualTo(RiskProvenance.RULE);
        assertThat(last.expectedDelayMinutes()).isEqualTo(10);
        assertThat(last.projectedArrivalAt()).isEqualTo(DAY.atTime(12, 10).atOffset(ZONE));
        assertThat(risk.worstStopSequence()).isEqualTo(3);
        assertThat(risk.band()).isEqualTo(RiskBand.HIGH);
        assertThat(risk.stops().get(1).band()).isEqualTo(RiskBand.LOW);
    }

    @Test
    @DisplayName("a live estimate for the next stop replaces the plan's running delay")
    void liveEstimateWins() {
        UUID trip = UUID.randomUUID();
        OffsetDateTime planned = DAY.atTime(9, 0).atOffset(ZONE);
        PunctualityStop next = stop(trip, 1, "PENDING", DAY.atTime(11, 0).atOffset(ZONE), planned, null, null,
                planned, planned);

        TripRisk risk = SERVICE.scoreTrip(List.of(next), null, DelayRiskPredictor.Settings.defaults(),
                new DelayRiskService.LiveEta(next.stopId(), DAY.atTime(12, 20).atOffset(ZONE)), NOW);

        assertThat(risk.liveEstimate()).isTrue();
        assertThat(risk.runningDelayMinutes()).isEqualTo(80);
        assertThat(risk.stops().get(0).expectedDelayMinutes()).isEqualTo(20);
        assertThat(risk.band()).isEqualTo(RiskBand.HIGH);
    }

    @Test
    @DisplayName("the live map's estimate counts only when it comes from the vehicle's position, not from the plan")
    void readsTheLiveMapByTheBasisOfItsEstimate() {
        OffsetDateTime planned = DAY.atTime(9, 0).atOffset(ZONE);
        PunctualityStop next = stop(UUID.randomUUID(), 1, "PENDING", DAY.atTime(11, 0).atOffset(ZONE), planned, null,
                null, planned, planned);

        TripRisk fromPosition = riskWithMapEstimate(next, EtaBasis.LIVE_POSITION);
        assertThat(fromPosition.liveEstimate()).isTrue();
        assertThat(fromPosition.runningDelayMinutes()).isEqualTo(80);
        assertThat(riskWithMapEstimate(next, EtaBasis.PLAN).liveEstimate()).isFalse();
    }

    /** The trip's risk when the live map expects the vehicle at 12:20, on that basis. */
    private static TripRisk riskWithMapEstimate(PunctualityStop next, EtaBasis basis) {
        CompanyScope scope = new CompanyScope(UUID.randomUUID(), "TST", "Test", "America/Lima", UUID.randomUUID(),
                "ORG", "Org", Set.of(Permission.MONITORING_TRANSPORT_READ));
        StopPunctualityService punctuality = mock(StopPunctualityService.class);
        when(punctuality.openStops(any(), any(), anyBoolean(), anyInt())).thenReturn(List.of(next));
        DelayRiskModelStore store = mock(DelayRiskModelStore.class);
        when(store.load(any())).thenReturn(Optional.empty());
        LiveFleetView.NextStop onTheMap = new LiveFleetView.NextStop(next.stopId(), 1, "Bodega 1", null, null,
                StopExecutionStatus.PENDING, null, null, DAY.atTime(12, 20).atOffset(ZONE), basis,
                EtaSource.FALLBACK, 20);
        LiveFleetView.Vehicle vehicle = new LiveFleetView.Vehicle(next.tripId(), "SH-7", TripStatus.IN_TRANSIT, null,
                null, null, null, null, MarkerState.LATE, Signal.LIVE, ScheduleState.LATE, null, onTheMap, 0, 1, 0,
                false);
        LiveFleetService liveFleet = mock(LiveFleetService.class);
        when(liveFleet.fleet(scope)).thenReturn(new LiveFleetView(NOW, 600, 25,
                new LiveFleetView.Totals(1, 0, 0, 1, 0, 0), List.of(vehicle)));
        DelayRiskService service = new DelayRiskService(punctuality, liveFleet, store, DelayRiskProperties.defaults(),
                null, null, Clock.fixed(NOW.toInstant(), ZONE));
        return service.trips(scope, DAY).trips().getFirst();
    }

    @Test
    @DisplayName("history's slow legs and long services push the projection of the stops after them")
    void historyPushesTheProjection() {
        UUID trip = UUID.randomUUID();
        OffsetDateTime planned = DAY.atTime(9, 0).atOffset(ZONE);
        PunctualityStop first = stop(trip, 1, "PENDING", DAY.atTime(10, 0).atOffset(ZONE), planned, null, null,
                planned, planned);
        DelayRiskModel model = new DelayRiskModel(DelayRiskModel.CURRENT_VERSION, NOW, DAY, DAY, 100, 20, 8, 1, 0, 15,
                Map.of(), Map.of(DEST_NORTH.toString(), new DelayRiskModel.SegmentStats(10, 1.5, 10, 30)), Map.of());

        TripRisk risk = SERVICE.scoreTrip(List.of(first), model, DelayRiskPredictor.Settings.defaults(), null, NOW);

        // A 60-minute leg that runs 1.5x: projected 30 minutes later than the stamped 10:00.
        assertThat(risk.stops().get(0).projectedArrivalAt()).isEqualTo(DAY.atTime(10, 30).atOffset(ZONE));
        assertThat(risk.provenance()).isEqualTo(RiskProvenance.HISTORY);
    }
}
