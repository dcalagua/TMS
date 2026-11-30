package com.ebim.tms.shared.geocoding;

/**
 * Address to coordinates (ADR-010 addendum, migration V79).
 *
 * <p>The same shape as {@code RoutingPort} and {@code TrackingProviderPort}: a port with a
 * do-nothing default ({@code NONE}) and one adapter for a service anybody can run themselves
 * (Nominatim). A commercial geocoder (Google, HERE, Mapbox) is one more implementation selected by
 * {@code tms.geocoding.provider} in {@link GeocodingConfig}; no caller changes.
 *
 * <p><b>Never throws for an address it could not place.</b> A provider that is off, slow or
 * refusing answers {@link GeocodeResult.Status#UNAVAILABLE}; an address with no match answers
 * {@link GeocodeResult.Status#NOT_FOUND}. Geocoding proposes coordinates to a person or to a
 * bounded bulk job; it never blocks saving a location, which can always be placed by hand.
 *
 * <p><b>What it is sent.</b> The address parts of a location and nothing else - no company, no user,
 * no customer name. The adapter identifies itself with a generic product User-Agent.
 */
public interface GeocodingPort {

    /** Stable name recorded as provenance, e.g. {@code NOMINATIM} or {@code NONE}. */
    String providerName();

    /** Whether a call can produce candidates at all. False for {@code NONE}. */
    boolean isAvailable();

    /** Candidates, best first, at most {@code limit}. Never throws for a geocoding failure. */
    GeocodeResult geocode(GeocodeQuery query, int limit);
}
