package com.ebim.tms.shared.geocoding;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * One place a geocoder thinks an address could be.
 *
 * @param latitude   WGS84, six decimals - the scale {@code tms.location.latitude} keeps
 * @param longitude  WGS84, six decimals
 * @param label      the provider's own description of what it matched, shown to the person choosing
 * @param precision  how fine the match is - see {@link GeoPrecision}
 * @param confidence 0 to 1, how much this adapter trusts the match. Comparable between candidates of
 *                   one answer, not between providers
 * @param provider   a stable name of what produced it, for provenance
 */
@DeclaredNullability
public record GeocodeCandidate(
        BigDecimal latitude,
        BigDecimal longitude,
        String label,
        GeoPrecision precision,
        BigDecimal confidence,
        String provider) {

    public GeocodeCandidate {
        if (latitude == null || longitude == null) {
            throw new IllegalArgumentException("a candidate needs both coordinates");
        }
        if (latitude.abs().compareTo(BigDecimal.valueOf(90)) > 0
                || longitude.abs().compareTo(BigDecimal.valueOf(180)) > 0) {
            throw new IllegalArgumentException("candidate coordinates out of range");
        }
        if (precision == null || provider == null || provider.isBlank()) {
            throw new IllegalArgumentException("a candidate must carry its precision and provider");
        }
        latitude = latitude.setScale(6, RoundingMode.HALF_UP);
        longitude = longitude.setScale(6, RoundingMode.HALF_UP);
        confidence = confidence == null ? BigDecimal.ZERO
                : confidence.max(BigDecimal.ZERO).min(BigDecimal.ONE).setScale(2, RoundingMode.HALF_UP);
        label = label == null || label.isBlank()
                ? latitude.toPlainString() + ", " + longitude.toPlainString()
                : label;
    }
}
