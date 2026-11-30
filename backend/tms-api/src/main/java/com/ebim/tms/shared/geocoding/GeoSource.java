package com.ebim.tms.shared.geocoding;

/**
 * How a location's coordinates were obtained (migration V79). Persisted as text and mirrored by
 * {@code ck_location_geo_source}.
 *
 * <p>Absent (null) is its own answer: "not recorded", which is what every point older than V79
 * carries. It is deliberately not folded into {@link #MANUAL}, because claiming somebody typed a
 * point nobody knows the origin of would be inventing a fact.
 */
public enum GeoSource {

    /** Typed, clicked on the map, imported from a sheet or sent by an integration. */
    MANUAL,

    /** Chosen from, or applied by, the {@link GeocodingPort}. Carries a {@link GeoPrecision}. */
    GEOCODED,

    /** Taken from a device standing at the place. */
    FIELD_CAPTURED
}
