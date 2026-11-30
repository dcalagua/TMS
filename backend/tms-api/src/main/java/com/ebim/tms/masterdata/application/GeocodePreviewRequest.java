package com.ebim.tms.masterdata.application;

import jakarta.validation.constraints.Size;

/**
 * An address to look up (V79, {@code POST /masterdata/locations/geocode-preview}).
 *
 * <p>The address parts as the location form holds them, saved or not: a person placing a new
 * location has nothing saved yet, and one correcting an address wants the candidates for what they
 * just typed. The sizes are {@link LocationRequest}'s.
 */
public record GeocodePreviewRequest(
        @Size(max = 500) String address,
        @Size(max = 120) String district,
        @Size(max = 120) String province,
        @Size(max = 120) String department,
        @Size(max = 60) String country) {
}
