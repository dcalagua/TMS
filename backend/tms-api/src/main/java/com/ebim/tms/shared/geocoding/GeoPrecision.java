package com.ebim.tms.shared.geocoding;

/**
 * How fine a geocoded match is (migration V79). Persisted as text and mirrored by
 * {@code ck_location_geo_precision}.
 *
 * <p>Four levels and not a score, because what a planner needs to decide is categorical: a point
 * on the building can be sequenced, a point in the middle of the district cannot be trusted to
 * order two stops in it. Ordered finest first, so {@link #isAtLeast} reads naturally.
 */
public enum GeoPrecision {

    /** The building or the house number itself. */
    ADDRESS,

    /** The street, without the number. Good enough to sequence a route, not to find a gate. */
    STREET,

    /** A neighbourhood, district or town - the centre of it. */
    LOCALITY,

    /** A province, department or larger. Useful to see the country on a map, nothing more. */
    REGION;

    /** Whether this is at least as fine as {@code coarsest}. */
    public boolean isAtLeast(GeoPrecision coarsest) {
        return ordinal() <= coarsest.ordinal();
    }
}
