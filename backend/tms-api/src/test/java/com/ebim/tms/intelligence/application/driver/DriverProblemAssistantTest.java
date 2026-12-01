package com.ebim.tms.intelligence.application.driver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ebim.tms.intelligence.application.AiAssistant;
import com.ebim.tms.intelligence.application.AiAvailability;
import com.ebim.tms.intelligence.application.AiContent;
import com.ebim.tms.intelligence.application.AiFeatures;
import com.ebim.tms.intelligence.application.AiNarrationStatus;
import com.ebim.tms.intelligence.application.AiRequest;
import com.ebim.tms.intelligence.application.AiResult;
import com.ebim.tms.planning.application.PortalStopView;
import com.ebim.tms.planning.application.PortalTripDetailView;
import com.ebim.tms.planning.application.PortalTripService;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.security.CompanyScope;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import tools.jackson.databind.json.JsonMapper;

class DriverProblemAssistantTest {

    private static final UUID TRIP = UUID.randomUUID();
    private static final UUID STOP = UUID.randomUUID();
    private static final CompanyScope SCOPE = new CompanyScope(UUID.randomUUID(), "C1", "Company", "America/Lima",
            UUID.randomUUID(), "O1", "Org", Set.of(), UUID.randomUUID());

    private final PortalTripService portal = mock(PortalTripService.class);
    private final AiAssistant assistant = mock(AiAssistant.class);
    private final DriverProblemAssistant driver = new DriverProblemAssistant(portal, assistant,
            JsonMapper.builder().build(), Clock.fixed(Instant.parse("2026-11-30T15:00:00Z"), ZoneOffset.UTC));

    private void tripWithOneStop() {
        PortalStopView stop = Mockito.mock(PortalStopView.class);
        when(stop.stopId()).thenReturn(STOP);
        when(portal.detail(SCOPE, TRIP)).thenReturn(new PortalTripDetailView(null, false, List.of(stop), List.of()));
    }

    @Test
    @DisplayName("the suggestion comes from the portal's catalogue; only the driver's text and the catalogue are sent")
    void classifies() {
        tripWithOneStop();
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.ENABLED);
        when(assistant.complete(eq(SCOPE), any())).thenReturn(AiResult.ok(
                "{\"category\":\"CUSTOMER_CLOSED\",\"description\":\"Llegué a las 10:20 y el local estaba cerrado.\","
                        + "\"urgency\":\"MEDIUM\",\"confidence\":\"HIGH\"}", "scripted", 300, 60));

        ProblemClassificationView view = driver.classify(SCOPE, TRIP, new ProblemClassificationRequest(
                ProblemContext.STOP_FAILURE, "llegue a las diez veinte y estaba cerrado el local nadie abre", STOP));

        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.GENERATED);
        assertThat(view.category()).isEqualTo("CUSTOMER_CLOSED");
        assertThat(view.description()).startsWith("Llegué");
        assertThat(view.allowed()).containsExactly("CUSTOMER_CLOSED", "ADDRESS_NOT_FOUND", "DELIVERY_REJECTED",
                "DELIVERY_FAILED", "OTHER");

        ArgumentCaptor<AiRequest> sent = ArgumentCaptor.forClass(AiRequest.class);
        verify(assistant).complete(eq(SCOPE), sent.capture());
        assertThat(sent.getValue().feature()).isEqualTo(AiFeatures.DRIVER_INCIDENT_ASSIST);
        assertThat(sent.getValue().cacheKey()).isNull();
        String user = ((AiContent.Text) sent.getValue().content().get(0)).text();
        assertThat(user).contains("nadie abre", "CUSTOMER_CLOSED").doesNotContain(STOP.toString(), TRIP.toString());
    }

    @Test
    @DisplayName("a trip-level incident never offers the stop-only types, nor the load-check type")
    void catalogues() {
        assertThat(DriverProblemAssistant.allowed(ProblemContext.INCIDENT, false))
                .containsExactly("TRAFFIC_DELAY", "VEHICLE_BREAKDOWN", "OTHER");
        assertThat(DriverProblemAssistant.allowed(ProblemContext.INCIDENT, true))
                .doesNotContain("LOAD_DISCREPANCY").contains("DELIVERY_REJECTED");
        assertThat(DriverProblemAssistant.allowed(ProblemContext.DELIVERY, true))
                .containsExactly("DELIVERED", "PARTIAL", "REJECTED", "FAILED", "NOT_ATTEMPTED");
    }

    @Test
    @DisplayName("a value outside the catalogue is no suggestion (FAILED), never passed on")
    void outsideTheCatalogue() {
        tripWithOneStop();
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.ENABLED);
        when(assistant.complete(eq(SCOPE), any())).thenReturn(AiResult.ok(
                "{\"category\":\"CUSTOMER_CLOSED\",\"description\":\"x\",\"urgency\":\"LOW\",\"confidence\":\"LOW\"}",
                "scripted", 1, 1));

        ProblemClassificationView view = driver.classify(SCOPE, TRIP,
                new ProblemClassificationRequest(ProblemContext.INCIDENT, "mucho tráfico", null));

        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.FAILED);
        assertThat(view.category()).isNull();
    }

    @Test
    @DisplayName("AI off: no call, no suggestion; a stop of another trip is 404; a stop form needs a stop")
    void guards() {
        tripWithOneStop();
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.INSTALLATION_DISABLED);

        ProblemClassificationView view = driver.classify(SCOPE, TRIP,
                new ProblemClassificationRequest(ProblemContext.INCIDENT, "se pinchó la llanta", null));
        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.INSTALLATION_DISABLED);
        verify(assistant, never()).complete(any(), any());

        assertThatThrownBy(() -> driver.classify(SCOPE, TRIP, new ProblemClassificationRequest(
                ProblemContext.STOP_FAILURE, "cerrado", UUID.randomUUID())))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> driver.classify(SCOPE, TRIP, new ProblemClassificationRequest(
                ProblemContext.DELIVERY, "rechazó", null)))
                .isInstanceOf(InvalidRequestException.class);
    }
}
