package com.ebim.tms.intelligence.application.addresses;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ebim.tms.intelligence.application.AiAssistant;
import com.ebim.tms.intelligence.application.AiAvailability;
import com.ebim.tms.intelligence.application.AiContent;
import com.ebim.tms.intelligence.application.AiFeatures;
import com.ebim.tms.intelligence.application.AiNarrationStatus;
import com.ebim.tms.intelligence.application.AiRequest;
import com.ebim.tms.intelligence.application.AiResult;
import com.ebim.tms.masterdata.application.GeocodePreviewRequest;
import com.ebim.tms.masterdata.application.GeocodePreviewView;
import com.ebim.tms.masterdata.application.LocationGeocodingService;
import com.ebim.tms.masterdata.application.LocationService;
import com.ebim.tms.masterdata.domain.GeocodeDecision;
import com.ebim.tms.shared.geocoding.GeoPrecision;
import com.ebim.tms.shared.geocoding.GeocodeCandidate;
import com.ebim.tms.shared.geocoding.GeocodeResult;
import com.ebim.tms.shared.security.CompanyScope;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

/** IA-5 with a mocked {@link AiAssistant} and geocoder. */
class AddressNormalizerTest {

    private static final CompanyScope SCOPE = new CompanyScope(UUID.randomUUID(), "C1", "Company", "America/Lima",
            UUID.randomUUID(), "ORG", "Org", Set.of());
    private static final GeocodePreviewRequest MESSY = new GeocodePreviewRequest(
            "Av. Javier Prado E. 4200 - Surco (frente al Jockey)", null, null, null, "PE");
    private static final String ANSWER = """
            {"street": "Avenida Javier Prado Este", "number": "4200", "district": "Santiago de Surco",
             "city": "Lima", "region": "Lima", "country": "pe", "reference": "Frente al Jockey Plaza",
             "confidence": 0.9}""";

    private final AiAssistant assistant = mock(AiAssistant.class);
    private final AddressNormalizer normalizer = new AddressNormalizer(assistant, JsonMapper.builder().build());

    @Test
    @DisplayName("the parts come back, the reference is separated and the geocoded line is built in Java")
    void normalises() {
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.ENABLED);
        when(assistant.complete(eq(SCOPE), any())).thenReturn(AiResult.ok(ANSWER, "scripted", 200, 60));

        AddressNormalizationView view = normalizer.normalize(SCOPE, MESSY);

        assertThat(view.aiStatus()).isEqualTo(AiNarrationStatus.GENERATED);
        assertThat(view.street()).isEqualTo("Avenida Javier Prado Este");
        assertThat(view.district()).isEqualTo("Santiago de Surco");
        assertThat(view.country()).isEqualTo("PE");
        assertThat(view.reference()).isEqualTo("Frente al Jockey Plaza");
        assertThat(view.normalizedLine()).isEqualTo("Avenida Javier Prado Este 4200, Santiago de Surco, Lima");
        assertThat(view.original()).contains("frente al Jockey");

        ArgumentCaptor<AiRequest> sent = ArgumentCaptor.forClass(AiRequest.class);
        verify(assistant).complete(eq(SCOPE), sent.capture());
        assertThat(sent.getValue().feature()).isEqualTo(AiFeatures.ADDRESS_NORMALIZER);
        assertThat(((AiContent.Text) sent.getValue().content().get(0)).text()).contains("Javier Prado")
                .doesNotContain(SCOPE.companyId().toString());
    }

    @Test
    @DisplayName("AI off, nothing to normalise, or an answer without a street: no parts and a reason")
    void withoutParts() {
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.INSTALLATION_DISABLED);
        assertThat(normalizer.normalize(SCOPE, MESSY).aiStatus()).isEqualTo(AiNarrationStatus.INSTALLATION_DISABLED);
        assertThat(normalizer.normalize(SCOPE, new GeocodePreviewRequest(" ", null, null, null, "PE")).aiStatus())
                .isEqualTo(AiNarrationStatus.NOTHING_TO_NARRATE);
        verify(assistant, never()).complete(any(), any());

        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.ENABLED);
        when(assistant.complete(eq(SCOPE), any())).thenReturn(AiResult.ok("{\"street\": \"\"}", "m", 1, 1));
        AddressNormalizationView empty = normalizer.normalize(SCOPE, MESSY);
        assertThat(empty.aiStatus()).isEqualTo(AiNarrationStatus.FAILED);
        assertThat(empty.street()).isNull();
    }

    @Test
    @DisplayName("geocoding: a clean raw answer is kept; an ambiguous one is retried with the normalised line")
    void geocodingRetry() {
        LocationGeocodingService geocoding = mock(LocationGeocodingService.class);
        AiGeocodingService service = new AiGeocodingService(normalizer, geocoding, mock(LocationService.class));
        when(assistant.availability(eq(SCOPE), anyString())).thenReturn(AiAvailability.ENABLED);
        when(assistant.complete(eq(SCOPE), any())).thenReturn(AiResult.ok(ANSWER, "scripted", 200, 60));

        // Raw: two street-level matches kilometres apart - ambiguous.
        GeocodePreviewView ambiguous = new GeocodePreviewView("NOMINATIM", true, GeocodeResult.Status.FOUND,
                "Av. Javier Prado E. 4200 - Surco (frente al Jockey), Perú", List.of(
                        candidate("-12.0880", "-76.9760", "0.60"), candidate("-12.0500", "-77.0300", "0.58")));
        GeocodePreviewView precise = new GeocodePreviewView("NOMINATIM", true, GeocodeResult.Status.FOUND,
                "Avenida Javier Prado Este 4200, Santiago de Surco, Lima, Lima, Perú",
                List.of(candidate("-12.0866", "-76.9750", "0.90")));
        when(geocoding.preview(eq(SCOPE), eq(MESSY))).thenReturn(ambiguous);
        when(geocoding.preview(eq(SCOPE), eq(new GeocodePreviewRequest("Avenida Javier Prado Este 4200",
                "Santiago de Surco", "Lima", "Lima", "PE")))).thenReturn(precise);

        AiGeocodePreviewView view = service.preview(SCOPE, MESSY);

        assertThat(view.usedNormalized()).isTrue();
        assertThat(view.rawOutcome()).isEqualTo(GeocodeDecision.Outcome.AMBIGUOUS);
        assertThat(view.outcome()).isEqualTo(GeocodeDecision.Outcome.GEOCODED);
        assertThat(view.preview()).isEqualTo(precise);

        // A raw address that already geocodes is never second-guessed: one geocoder call.
        GeocodePreviewRequest clean = new GeocodePreviewRequest("Avenida Arequipa 100", "Lima", "Lima", "Lima", "PE");
        when(geocoding.preview(eq(SCOPE), eq(clean))).thenReturn(precise);
        AiGeocodePreviewView kept = service.preview(SCOPE, clean);
        assertThat(kept.usedNormalized()).isFalse();
        verify(geocoding, times(1)).preview(SCOPE, clean);
    }

    private static GeocodeCandidate candidate(String lat, String lon, String confidence) {
        return new GeocodeCandidate(new BigDecimal(lat), new BigDecimal(lon), "label", GeoPrecision.ADDRESS,
                new BigDecimal(confidence), "NOMINATIM");
    }
}
