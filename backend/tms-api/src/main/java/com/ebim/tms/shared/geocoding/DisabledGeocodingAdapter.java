package com.ebim.tms.shared.geocoding;

/**
 * {@code tms.geocoding.provider=NONE}, the default. Answers every question with
 * {@link GeocodeResult.Status#UNAVAILABLE} and makes no call - today's behaviour, where a person
 * places the point on the map.
 */
public final class DisabledGeocodingAdapter implements GeocodingPort {

    public static final String NAME = "NONE";

    @Override
    public String providerName() {
        return NAME;
    }

    @Override
    public boolean isAvailable() {
        return false;
    }

    @Override
    public GeocodeResult geocode(GeocodeQuery query, int limit) {
        return GeocodeResult.unavailable(NAME);
    }
}
