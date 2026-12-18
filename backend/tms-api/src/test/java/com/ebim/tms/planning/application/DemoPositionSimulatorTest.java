package com.ebim.tms.planning.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ebim.tms.planning.application.port.LiveFleetQueriesPort.OnRoadTrip;
import com.ebim.tms.planning.application.port.LiveFleetQueriesPort.StopRow;
import com.ebim.tms.planning.application.port.LiveFleetQueriesPort;
import com.ebim.tms.planning.application.port.PlanningRunStorePort;
import com.ebim.tms.planning.domain.PlanningRun;
import com.ebim.tms.shared.reference.DestinationLookupPort;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.OriginLookupPort;
import com.ebim.tms.shared.reference.TrackingIntakePort;
import com.ebim.tms.shared.reference.TrackingIntakeResult;
import com.ebim.tms.shared.reference.TrackingReport;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.CompanyScopeLoader;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;

class DemoPositionSimulatorTest {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-01T15:00:00Z");
    private static final UUID COMPANY = UUID.randomUUID();
    private static final CompanyScope SCOPE = new CompanyScope(COMPANY, "CO", "Company", "America/Lima",
            UUID.randomUUID(), "ORG", "Organization", Set.of());

    @Test
    @DisplayName("a trip on the road gets one point labelled 'demo-simulator', between its origin and next stop")
    void writesOneLabelledPointPerTrip() {
        LiveFleetQueriesPort queries = mock(LiveFleetQueriesPort.class);
        PlanningRunStorePort runs = mock(PlanningRunStorePort.class);
        OriginLookupPort origins = mock(OriginLookupPort.class);
        DestinationLookupPort destinations = mock(DestinationLookupPort.class);
        TrackingIntakePort intake = mock(TrackingIntakePort.class);

        UUID trip = UUID.randomUUID();
        UUID run = UUID.randomUUID();
        UUID originId = UUID.randomUUID();
        UUID destinationId = UUID.randomUUID();
        when(queries.onRoad(COMPANY, 2000)).thenReturn(List.of(new OnRoadTrip(trip, "SH-1", null, null, null, run,
                NOW.minusMinutes(6), null, "ABC-123", null, 1, 0, 0, null)));
        when(queries.stopsOf(eq(COMPANY), anyCollection())).thenReturn(List.of(new StopRow(UUID.randomUUID(), trip, 1,
                destinationId, "PENDING", null, null, null, null, null)));
        PlanningRun planningRun = mock(PlanningRun.class);
        when(planningRun.id()).thenReturn(run);
        when(planningRun.originId()).thenReturn(originId);
        when(runs.findByIdInAndCompanyId(anySet(), eq(COMPANY))).thenReturn(List.of(planningRun));
        when(origins.findAllInCompany(anySet(), eq(COMPANY))).thenReturn(Map.of(originId,
                new MasterReference(originId, "CD", "CD Lima", new BigDecimal("-12.000"), new BigDecimal("-77.000"),
                        null)));
        when(destinations.findAllInCompany(anySet(), eq(COMPANY))).thenReturn(Map.of(destinationId,
                new MasterReference(destinationId, "C1", "Cliente", new BigDecimal("-12.090"),
                        new BigDecimal("-77.000"), null)));
        when(intake.record(any(), anyList())).thenReturn(List.of(TrackingIntakeResult.recorded(0, UUID.randomUUID())));

        DemoPositionSimulator simulator = new DemoPositionSimulator(queries, runs, origins, destinations, intake,
                mock(CompanyScopeLoader.class), mock(PlatformTransactionManager.class),
                new DemoPositionSimulatorProperties(true, Duration.ofSeconds(60), 50.0, 1.0),
                Clock.fixed(NOW.toInstant(), ZoneOffset.UTC));

        assertThat(simulator.simulateCompany(SCOPE)).isEqualTo(1);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TrackingReport>> sent = ArgumentCaptor.forClass(List.class);
        verify(intake).record(eq(SCOPE), sent.capture());
        TrackingReport report = sent.getValue().getFirst();
        assertThat(report.provider()).isEqualTo(DemoPositionSimulator.PROVIDER);
        assertThat(report.shipmentNumber()).isEqualTo("SH-1");
        assertThat(report.occurredAt()).isEqualTo(NOW);
        assertThat(report.latitude().doubleValue()).isBetween(-12.090, -12.000);
        assertThat(report.speedKph().doubleValue()).isEqualTo(50.0);
    }

    @Test
    @DisplayName("off by default; the time-lapse multiplies the speed and is bounded")
    void propertiesDefaults() {
        DemoPositionSimulatorProperties defaults = new DemoPositionSimulatorProperties(null, null, null, null);
        assertThat(defaults.enabled()).isFalse();
        assertThat(defaults.interval()).isEqualTo(Duration.ofSeconds(60));
        assertThat(defaults.effectiveSpeedKph()).isEqualTo(35.0);
        assertThat(new DemoPositionSimulatorProperties(true, null, 40.0, 1000.0).effectiveSpeedKph())
                .isEqualTo(40.0 * 60);
    }
}
