package com.ebim.tms.intelligence.application.addresses;

import com.ebim.tms.masterdata.application.GeocodePreviewRequest;
import com.ebim.tms.masterdata.application.GeocodePreviewView;
import com.ebim.tms.masterdata.application.LocationGeocodingService;
import com.ebim.tms.masterdata.application.LocationService;
import com.ebim.tms.masterdata.application.LocationView;
import com.ebim.tms.masterdata.domain.GeocodeDecision;
import com.ebim.tms.shared.geocoding.GeocodeResult;
import com.ebim.tms.shared.security.CompanyScope;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * IA-5 inside the geocoding flow (V79, ADR-010 addendum): the address as typed goes to the geocoder
 * first, exactly as without AI; only when {@link GeocodeDecision} calls that answer ambiguous or not
 * found is the normalised line tried too, and the better of the two is shown. An address that
 * already geocodes cleanly is never changed by AI.
 *
 * <p>Previews only. Applying a candidate stays {@code POST /masterdata/locations/{id}/geocode}, or the
 * location form's save - a person's click either way. The bulk job's automatic writes are not
 * extended to AI-normalised answers: those come back here, one location at a time, for a person.
 *
 * <p>Lives in {@code intelligence} and calls {@code masterdata}'s application services, because no
 * business module may depend on AI (ADR-035); masterdata does not know this exists.
 */
@Service
public class AiGeocodingService {

    private final AddressNormalizer normalizer;
    private final LocationGeocodingService geocoding;
    private final LocationService locations;

    public AiGeocodingService(AddressNormalizer normalizer, LocationGeocodingService geocoding,
            LocationService locations) {
        this.normalizer = normalizer;
        this.geocoding = geocoding;
        this.locations = locations;
    }

    public AiGeocodePreviewView preview(CompanyScope scope, GeocodePreviewRequest request) {
        return preview(scope, null, request);
    }

    /** The same, for a saved location (the bulk drawer's ambiguous rows). 404 outside the company. */
    public AiGeocodePreviewView previewLocation(CompanyScope scope, UUID locationId) {
        LocationView location = locations.get(scope, locationId);
        return preview(scope, locationId, new GeocodePreviewRequest(location.address(), location.district(),
                location.province(), location.department(), location.country()));
    }

    private AiGeocodePreviewView preview(CompanyScope scope, UUID locationId, GeocodePreviewRequest request) {
        GeocodePreviewView raw = geocoding.preview(scope, request);
        GeocodeDecision.Verdict rawVerdict = GeocodeDecision.decide(asResult(raw));
        AddressNormalizationView normalization = normalizer.normalize(scope, request);

        boolean worthRetrying = raw.available() && rawVerdict.outcome() != GeocodeDecision.Outcome.GEOCODED
                && normalization.generated() && normalization.normalizedLine() != null
                && !normalization.normalizedLine().equalsIgnoreCase(raw.query());
        if (!worthRetrying) {
            return new AiGeocodePreviewView(locationId, normalization, raw, false, raw.status(), rawVerdict.outcome(),
                    rawVerdict.outcome(), rawVerdict.reason());
        }
        GeocodePreviewView normalized = geocoding.preview(scope, AddressNormalizer.asRequest(normalization));
        GeocodeDecision.Verdict normalizedVerdict = GeocodeDecision.decide(asResult(normalized));
        boolean better = rank(normalizedVerdict.outcome()) > rank(rawVerdict.outcome())
                || (rank(normalizedVerdict.outcome()) == rank(rawVerdict.outcome()) && raw.candidates().isEmpty()
                        && !normalized.candidates().isEmpty());
        if (better) {
            return new AiGeocodePreviewView(locationId, normalization, normalized, true, raw.status(),
                    rawVerdict.outcome(), normalizedVerdict.outcome(), normalizedVerdict.reason());
        }
        return new AiGeocodePreviewView(locationId, normalization, raw, false, raw.status(), rawVerdict.outcome(),
                rawVerdict.outcome(), rawVerdict.reason());
    }

    private static int rank(GeocodeDecision.Outcome outcome) {
        return switch (outcome) {
            case GEOCODED -> 2;
            case AMBIGUOUS -> 1;
            case FAILED -> 0;
        };
    }

    private static GeocodeResult asResult(GeocodePreviewView view) {
        GeocodeResult.Status status = view.available() ? view.status() : GeocodeResult.Status.UNAVAILABLE;
        return new GeocodeResult(status, view.provider(), view.candidates());
    }
}
