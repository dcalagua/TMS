package com.ebim.tms.masterdata.application;

import com.ebim.tms.shared.geocoding.GeocodeCandidate;
import com.ebim.tms.shared.geocoding.GeocodeResult;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.util.List;

/**
 * What the geocoder proposes for an address (V79). Nothing is written: the person chooses one of
 * {@link #candidates} and the form, or {@code POST /{id}/geocode}, applies it.
 *
 * @param provider  what answered, e.g. {@code NOMINATIM}, or {@code NONE} when geocoding is off
 * @param available false when geocoding is off or the provider could not be asked - the screen then
 *                  says "place it on the map" rather than "address not found"
 * @param status    {@code FOUND}, {@code NOT_FOUND} or {@code UNAVAILABLE}
 * @param query     the line that was searched, so the person sees what was asked
 */
@DeclaredNullability
public record GeocodePreviewView(
        String provider,
        boolean available,
        GeocodeResult.Status status,
        String query,
        List<GeocodeCandidate> candidates) {
}
