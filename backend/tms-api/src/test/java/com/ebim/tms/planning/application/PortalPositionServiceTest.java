package com.ebim.tms.planning.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ebim.tms.planning.application.port.DocumentDeliveryQueriesPort.PortalTripRow;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.reference.TrackingIntakeOutcome;
import com.ebim.tms.shared.reference.TrackingIntakePort;
import com.ebim.tms.shared.reference.TrackingIntakeResult;
import com.ebim.tms.shared.reference.TrackingReport;
import com.ebim.tms.shared.security.CompanyScope;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.access.AccessDeniedException;

class PortalPositionServiceTest {

    private static final UUID COMPANY = UUID.randomUUID();
    private static final UUID CARRIER = UUID.randomUUID();
    private static final UUID TRIP = UUID.randomUUID();
    private static final CompanyScope CARRIER_SCOPE = new CompanyScope(COMPANY, "CO", "Company", "America/Lima",
            UUID.randomUUID(), "ORG", "Organization", Set.of(), CARRIER);
    private static final CompanyScope OFFICE_SCOPE = new CompanyScope(COMPANY, "CO", "Company", "America/Lima",
            UUID.randomUUID(), "ORG", "Organization", Set.of());

    private PortalTripService portal;
    private TrackingIntakePort intake;
    private PortalPositionService service;

    @BeforeEach
    void setUp() {
        portal = mock(PortalTripService.class);
        intake = mock(TrackingIntakePort.class);
        service = new PortalPositionService(portal, intake);
    }

    @Test
    @DisplayName("writes through the tracking intake as 'carrier-portal' with the key as the correlation")
    void writesThroughTheIntake() {
        trip(TripStatus.IN_TRANSIT);
        when(intake.recordTolerant(eq(CARRIER_SCOPE), anyList())).thenReturn(List.of(
                TrackingIntakeResult.recorded(0, UUID.randomUUID())));

        PortalPositionResult result = service.report(CARRIER_SCOPE, TRIP, " key-1 ", request(point("12")));

        assertThat(result).isEqualTo(new PortalPositionResult(1, 0, 0));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TrackingReport>> sent = ArgumentCaptor.forClass(List.class);
        verify(intake).recordTolerant(eq(CARRIER_SCOPE), sent.capture());
        TrackingReport report = sent.getValue().getFirst();
        assertThat(report.provider()).isEqualTo("carrier-portal");
        assertThat(report.shipmentNumber()).isEqualTo("SH-0001");
        assertThat(report.correlationReference()).isEqualTo("key-1");
        assertThat(report.externalVehicleReference()).isEqualTo("ABC-123");
    }

    @Test
    @DisplayName("an imprecise fix is skipped before the intake; replays and thinning count as skipped, never refused")
    void skipsImpreciseFixesAndCountsOutcomes() {
        trip(TripStatus.IN_TRANSIT);
        when(intake.recordTolerant(eq(CARRIER_SCOPE), anyList())).thenReturn(List.of(
                TrackingIntakeResult.skipped(0, TrackingIntakeOutcome.DUPLICATE),
                TrackingIntakeResult.refused(1, TrackingIntakeOutcome.INVALID, "future")));

        PortalPositionResult result = service.report(CARRIER_SCOPE, TRIP, "key-2",
                request(point("5"), point("2500"), point(null)));

        assertThat(result).isEqualTo(new PortalPositionResult(0, 2, 1));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TrackingReport>> sent = ArgumentCaptor.forClass(List.class);
        verify(intake).recordTolerant(eq(CARRIER_SCOPE), sent.capture());
        assertThat(sent.getValue()).extracting(TrackingReport::correlationReference)
                .containsExactly("key-2#0", "key-2#2");
    }

    @Test
    @DisplayName("only while the trip is on the road: anything else is a 409 and nothing is written")
    void onlyWhileOnTheRoad() {
        trip(TripStatus.COMPLETED);
        assertThatThrownBy(() -> service.report(CARRIER_SCOPE, TRIP, "key-3", request(point("5"))))
                .isInstanceOf(ConflictException.class);
        verify(intake, never()).recordTolerant(any(), anyList());
    }

    @Test
    @DisplayName("a carrier user only, with an Idempotency-Key")
    void carrierUserWithKey() {
        trip(TripStatus.IN_TRANSIT);
        assertThatThrownBy(() -> service.report(OFFICE_SCOPE, TRIP, "key", request(point("5"))))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.report(CARRIER_SCOPE, TRIP, "  ", request(point("5"))))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> service.report(CARRIER_SCOPE, TRIP, "k".repeat(129), request(point("5"))))
                .isInstanceOf(InvalidRequestException.class);
        verify(intake, never()).recordTolerant(any(), anyList());
    }

    @Test
    @DisplayName("source: PORTAL_WEB by default, ANDROID_APP for the driver app, nothing else (review NS-03)")
    void sourceMapsToTheProvider() {
        assertThat(PortalPositionService.providerOf(null)).isEqualTo("carrier-portal");
        assertThat(PortalPositionService.providerOf("PORTAL_WEB")).isEqualTo("carrier-portal");
        assertThat(PortalPositionService.providerOf("android_app")).isEqualTo("carrier-app");
        assertThatThrownBy(() -> PortalPositionService.providerOf("not a slug!"))
                .isInstanceOf(InvalidRequestException.class);
        // Review NS-03: a phone cannot post as the company's telematics feed, nor invent feeds to escape the
        // sampling floor.
        for (String impersonated : java.util.List.of("geotab", "wialon", "gps-webhook", "Sitrack", "a1")) {
            assertThatThrownBy(() -> PortalPositionService.providerOf(impersonated))
                    .isInstanceOf(InvalidRequestException.class);
        }
    }

    @Test
    @DisplayName("a batch correlation stays within 128 characters")
    void correlationFitsTheColumn() {
        String key = "k".repeat(128);
        assertThat(PortalPositionService.correlation(key, 0, 1)).isEqualTo(key);
        assertThat(PortalPositionService.correlation(key, 49, 50)).hasSize(128).endsWith("#49");
    }

    private void trip(TripStatus status) {
        when(portal.visibleTrip(CARRIER_SCOPE, TRIP)).thenReturn(new PortalTripRow(TRIP, "SH-0001", status,
                LocalDate.now(), UUID.randomUUID(), null, null, OffsetDateTime.now(), "ABC-123", "Juan", 1, 0, 0, 0,
                0, 0, 0, 0, 0));
    }

    private static PortalPositionRequest request(PortalPositionRequest.Point... points) {
        return new PortalPositionRequest(List.of(points));
    }

    private static PortalPositionRequest.Point point(String accuracy) {
        return new PortalPositionRequest.Point(OffsetDateTime.now().minusSeconds(30), new BigDecimal("-12.05"),
                new BigDecimal("-77.04"), accuracy == null ? null : new BigDecimal(accuracy), null, null);
    }
}
