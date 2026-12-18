package com.ebim.tms.intelligence.application.hub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ebim.tms.intelligence.application.copilot.CopilotFactCollector;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskService;
import com.ebim.tms.intelligence.application.delayrisk.DelayRiskViews;
import com.ebim.tms.intelligence.application.port.AiHubSettingsStore;
import com.ebim.tms.intelligence.domain.copilot.Finding;
import com.ebim.tms.intelligence.domain.copilot.FindingCode;
import com.ebim.tms.intelligence.domain.copilot.FindingItem;
import com.ebim.tms.intelligence.domain.copilot.FindingSeverity;
import com.ebim.tms.intelligence.domain.delayrisk.RiskBand;
import com.ebim.tms.intelligence.domain.delayrisk.RiskProvenance;
import com.ebim.tms.shared.notification.NotificationPublisher;
import com.ebim.tms.shared.notification.NotificationRequest;
import com.ebim.tms.shared.notification.NotificationType;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

/** Proactive AI alerts: which trips ring, how they are keyed, and that a company can switch them off. */
class ProactiveAiAlertServiceTest {

    private static final UUID COMPANY = UUID.fromString("a1a1a1a1-0000-4000-8000-000000000001");
    private static final LocalDate DAY = LocalDate.of(2026, 11, 30);
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-11-30T15:00:00-05:00");
    private static final UUID ON_ROAD = UUID.fromString("b1b1b1b1-0000-4000-8000-000000000001");
    private static final UUID NOT_LEFT = UUID.fromString("b1b1b1b1-0000-4000-8000-000000000002");
    private static final UUID MEDIUM = UUID.fromString("b1b1b1b1-0000-4000-8000-000000000003");

    private static DelayRiskViews.TripRisk trip(UUID id, String shipment, String status, double probability,
            RiskBand band) {
        return new DelayRiskViews.TripRisk(id, shipment, status, "Carrier", probability, band, 45L,
                RiskProvenance.HISTORY, 80, UUID.randomUUID(), 2, "North", List.of(), 30L, false, List.of());
    }

    private static DelayRiskViews.TripsView view(DelayRiskViews.TripRisk... trips) {
        return new DelayRiskViews.TripsView(DAY, NOW, null, List.of(trips));
    }

    private static CompanyScope scope(Set<Permission> permissions) {
        return new CompanyScope(COMPANY, "C", "Company", "America/Lima", UUID.randomUUID(), "O", "Org", permissions);
    }

    @Test
    @DisplayName("only a trip on the road rated HIGH rings, keyed TYPE:trip:date, with the probability as a percentage")
    void delayRiskAlerts() {
        List<NotificationRequest> alerts = ProactiveAiAlertService.delayRiskAlerts(view(
                trip(ON_ROAD, "SH-1", "IN_TRANSIT", 0.82, RiskBand.HIGH),
                trip(NOT_LEFT, "SH-2", "CONFIRMED", 0.91, RiskBand.HIGH),
                trip(MEDIUM, "SH-3", "IN_TRANSIT", 0.45, RiskBand.MEDIUM)), DAY, NOW);

        assertThat(alerts).hasSize(1);
        NotificationRequest alert = alerts.get(0);
        assertThat(alert.type()).isEqualTo(NotificationType.AI_DELAY_RISK_HIGH);
        assertThat(alert.entityId()).isEqualTo(ON_ROAD);
        assertThat(alert.entityLabel()).isEqualTo("SH-1");
        assertThat(alert.dedupeKey()).isEqualTo("AI_DELAY_RISK_HIGH:" + ON_ROAD + ":2026-11-30");
        assertThat(alert.messageArgs()).containsEntry("probability", 82L).containsEntry("trip", "SH-1")
                .containsEntry("stop", 2).containsEntry("minutes", 45L).containsEntry("provenance", "HISTORY");
    }

    @Test
    @DisplayName("a CRITICAL finding rings once per trip, whichever finding names it; other severities never")
    void criticalFindingAlerts() {
        UUID trip = UUID.fromString("c1c1c1c1-0000-4000-8000-000000000001");
        Finding late = new Finding(FindingCode.STOPS_PAST_WINDOW, FindingSeverity.CRITICAL, 2, "/trips/" + trip,
                List.of(new FindingItem("SH-9 #2 CLI-01", null, 75L, null, null, "/trips/" + trip),
                        new FindingItem("SH-9 #3 CLI-02", null, 64L, null, null, "/trips/" + trip)));
        Finding breakdown = new Finding(FindingCode.OPEN_EXCEPTIONS, FindingSeverity.CRITICAL, 1, "/incidents",
                List.of(new FindingItem("SH-9", "VEHICLE_BREAKDOWN", null, null, null, "/trips/" + trip)));
        Finding high = new Finding(FindingCode.TRIPS_OVERDUE, FindingSeverity.HIGH, 1, "/trips",
                List.of(new FindingItem("SH-10", null, null, null, null,
                        "/trips/c1c1c1c1-0000-4000-8000-000000000002")));
        Finding document = new Finding(FindingCode.FLEET_DOCUMENTS_EXPIRED, FindingSeverity.CRITICAL, 1,
                "/fleet/documents", List.of(new FindingItem("VH-1", "SOAT", -3L, null, null, "/fleet/documents")));

        List<NotificationRequest> alerts = ProactiveAiAlertService.criticalFindingAlerts(
                List.of(late, breakdown, high, document), DAY, NOW);

        assertThat(alerts).hasSize(1);
        assertThat(alerts.get(0).type()).isEqualTo(NotificationType.AI_CRITICAL_FINDING);
        assertThat(alerts.get(0).entityId()).isEqualTo(trip);
        assertThat(alerts.get(0).entityLabel()).as("the stop reference is cut to its shipment").isEqualTo("SH-9");
        assertThat(alerts.get(0).dedupeKey()).isEqualTo("AI_CRITICAL_FINDING:" + trip + ":2026-11-30");
        assertThat(alerts.get(0).messageArgs()).containsEntry("finding", "STOPS_PAST_WINDOW")
                .containsEntry("metric", 75L);
    }

    @Test
    @DisplayName("the same trip on another day is another fact")
    void dedupePerDay() {
        DelayRiskViews.TripsView risky = view(trip(ON_ROAD, "SH-1", "IN_TRANSIT", 0.9, RiskBand.HIGH));
        String today = ProactiveAiAlertService.delayRiskAlerts(risky, DAY, NOW).get(0).dedupeKey();
        String tomorrow = ProactiveAiAlertService.delayRiskAlerts(risky, DAY.plusDays(1), NOW).get(0).dedupeKey();
        assertThat(today).isNotEqualTo(tomorrow);
    }

    @Test
    @DisplayName("the sweep reads as the transport monitor, raises through the office bell, and never as the caller")
    void scanRaises() {
        DelayRiskService delayRisk = mock(DelayRiskService.class);
        CopilotFactCollector collector = mock(CopilotFactCollector.class);
        NotificationPublisher publisher = mock(NotificationPublisher.class);
        AiHubSettingsStore settings = mock(AiHubSettingsStore.class);
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        when(settings.load(COMPANY)).thenReturn(AiHubSettings.defaults());
        when(delayRisk.trips(any(), any())).thenReturn(view(trip(ON_ROAD, "SH-1", "IN_TRANSIT", 0.9, RiskBand.HIGH)));
        when(collector.collect(any(), any())).thenThrow(new IllegalStateException("tower down"));
        ProactiveAiAlertService service = new ProactiveAiAlertService(delayRisk, collector, publisher, settings,
                transactions, Clock.fixed(Instant.parse("2026-11-30T20:00:00Z"), ZoneOffset.UTC));

        CompanyScope caller = scope(Set.of(Permission.INTELLIGENCE_SETTINGS_MANAGE));
        ProactiveAiAlertService.ScanResult result = service.scan(caller);

        assertThat(result.enabled()).isTrue();
        assertThat(result.delayRisks()).isEqualTo(1);
        assertThat(result.criticalFindings()).as("a failed family is skipped, not fatal").isZero();
        ArgumentCaptor<CompanyScope> reader = ArgumentCaptor.forClass(CompanyScope.class);
        verify(delayRisk).trips(reader.capture(), any());
        assertThat(reader.getValue().permissions()).containsExactly(Permission.MONITORING_TRANSPORT_READ);
        assertThat(reader.getValue().companyId()).isEqualTo(COMPANY);
        ArgumentCaptor<NotificationRequest> raised = ArgumentCaptor.forClass(NotificationRequest.class);
        verify(publisher, times(1)).raise(any(), raised.capture());
        assertThat(raised.getValue().type()).isEqualTo(NotificationType.AI_DELAY_RISK_HIGH);
    }

    @Test
    @DisplayName("a company that switched proactive alerts off is not even read")
    void switchedOff() {
        DelayRiskService delayRisk = mock(DelayRiskService.class);
        CopilotFactCollector collector = mock(CopilotFactCollector.class);
        NotificationPublisher publisher = mock(NotificationPublisher.class);
        AiHubSettingsStore settings = mock(AiHubSettingsStore.class);
        when(settings.load(COMPANY)).thenReturn(new AiHubSettings(false, null));
        ProactiveAiAlertService service = new ProactiveAiAlertService(delayRisk, collector, publisher, settings,
                mock(PlatformTransactionManager.class), Clock.systemUTC());

        ProactiveAiAlertService.ScanResult result = service.scan(scope(Set.of()));

        assertThat(result.enabled()).isFalse();
        assertThat(result.raised()).isZero();
        verifyNoInteractions(delayRisk, collector);
        verify(publisher, never()).raise(any(), any());
    }

    @Test
    @DisplayName("the AI alert types are told only to holders of both the monitor's and the copilot's read")
    void disclosure() {
        assertThat(NotificationType.visibleTo(Set.of(Permission.MONITORING_TRANSPORT_READ)))
                .doesNotContain(NotificationType.AI_DELAY_RISK_HIGH, NotificationType.AI_CRITICAL_FINDING);
        assertThat(NotificationType.visibleTo(Set.of(Permission.INTELLIGENCE_COPILOT_READ))).isEmpty();
        assertThat(NotificationType.visibleTo(Set.of(Permission.MONITORING_TRANSPORT_READ,
                Permission.INTELLIGENCE_COPILOT_READ)))
                .contains(NotificationType.AI_DELAY_RISK_HIGH, NotificationType.AI_CRITICAL_FINDING);
    }

    @Test
    @DisplayName("trip links and shipment references are parsed defensively")
    void parsing() {
        assertThat(ProactiveAiAlertService.tripIdOf("/trips/" + ON_ROAD)).isEqualTo(ON_ROAD);
        assertThat(ProactiveAiAlertService.tripIdOf("/control-tower")).isNull();
        assertThat(ProactiveAiAlertService.tripIdOf(null)).isNull();
        assertThat(ProactiveAiAlertService.shipmentOf("SH-1 #2 X")).isEqualTo("SH-1");
        assertThat(ProactiveAiAlertService.shipmentOf("SH-1")).isEqualTo("SH-1");
    }
}
