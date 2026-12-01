package com.ebim.tms.shared.geocoding;

import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * What to look up: the address parts a location already has, in the order a person would write
 * them on an envelope.
 *
 * <p>Parts rather than one string so that an adapter for a service with a structured search can
 * use them as such, and so the free-text form ({@link #freeText()}) is built in one place.
 *
 * @param address    street and number, e.g. "Av. Javier Prado Este 4200"
 * @param district   district or neighbourhood
 * @param province   province, canton or city
 * @param department department, state or region
 * @param country    ISO 3166-1 alpha-2 code, as {@code tms.location.country} stores it, or a name
 */
public record GeocodeQuery(String address, String district, String province, String department, String country) {

    public GeocodeQuery {
        address = clean(address);
        district = clean(district);
        province = clean(province);
        department = clean(department);
        country = clean(country);
    }

    /** One line, comma separated, blanks and repeats dropped ("Lima, Lima" says Lima once). */
    public String freeText() {
        return Stream.of(address, district, province, department, countryName())
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.joining(", "));
    }

    /** Whether there is anything to look up beyond the country - a country alone is not an address. */
    public boolean isSearchable() {
        return address != null || district != null || province != null || department != null;
    }

    /** The two-letter code in lower case for a {@code countrycodes} filter, or null if not a code. */
    public String countryCode() {
        return country != null && country.length() == 2 ? country.toLowerCase(Locale.ROOT) : null;
    }

    private String countryName() {
        if (country == null) {
            return null;
        }
        if (country.length() != 2) {
            return country;
        }
        String name = Locale.of("", country.toUpperCase(Locale.ROOT)).getDisplayCountry(Locale.of("es"));
        return name.isBlank() ? country : name;
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
