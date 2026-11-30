package com.ebim.tms.shared.geocoding;

import java.util.List;

/**
 * What a geocoding call produced.
 *
 * <p>Three outcomes kept apart because a person acts on them differently: {@link Status#FOUND}
 * offers something to choose, {@link Status#NOT_FOUND} means "write the address differently", and
 * {@link Status#UNAVAILABLE} means "nothing was asked" - the provider is off, unreachable or
 * refused - and no rewording will help.
 */
public record GeocodeResult(Status status, String provider, List<GeocodeCandidate> candidates) {

    public enum Status { FOUND, NOT_FOUND, UNAVAILABLE }

    public GeocodeResult {
        candidates = candidates == null ? List.of() : List.copyOf(candidates);
        if (status == Status.FOUND && candidates.isEmpty()) {
            status = Status.NOT_FOUND;
        }
    }

    public static GeocodeResult found(String provider, List<GeocodeCandidate> candidates) {
        return new GeocodeResult(Status.FOUND, provider, candidates);
    }

    public static GeocodeResult notFound(String provider) {
        return new GeocodeResult(Status.NOT_FOUND, provider, List.of());
    }

    public static GeocodeResult unavailable(String provider) {
        return new GeocodeResult(Status.UNAVAILABLE, provider, List.of());
    }
}
