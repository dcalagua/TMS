package com.ebim.tms.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.shared.geocoding.GeoPrecision;
import com.ebim.tms.shared.geocoding.GeoSource;
import com.ebim.tms.shared.geocoding.GeocodeCandidate;
import com.ebim.tms.shared.geocoding.GeocodeResult;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * What the bulk geocoder may write without a person (V79), and how a location keeps its
 * coordinates' provenance in step with the coordinates.
 */
class GeocodeDecisionTest {

    private static GeocodeCandidate candidate(String lat, String lon, GeoPrecision precision, String confidence) {
        return new GeocodeCandidate(new BigDecimal(lat), new BigDecimal(lon), "x", precision,
                new BigDecimal(confidence), "NOMINATIM");
    }

    @Nested
    @DisplayName("the bulk decision")
    class Decision {

        @Test
        @DisplayName("one street-or-better match is applied")
        void singleGoodMatch() {
            GeocodeDecision.Verdict verdict = GeocodeDecision.decide(GeocodeResult.found("NOMINATIM",
                    List.of(candidate("-12.0897", "-76.9714", GeoPrecision.ADDRESS, "0.80"))));

            assertThat(verdict.outcome()).isEqualTo(GeocodeDecision.Outcome.GEOCODED);
            assertThat(verdict.chosen().latitude()).isEqualByComparingTo("-12.0897");
        }

        @Test
        @DisplayName("the centre of a district is not where the truck stops: ambiguous, not applied")
        void lowPrecision() {
            GeocodeDecision.Verdict verdict = GeocodeDecision.decide(GeocodeResult.found("NOMINATIM",
                    List.of(candidate("-12.145", "-76.991", GeoPrecision.LOCALITY, "0.47"))));

            assertThat(verdict.outcome()).isEqualTo(GeocodeDecision.Outcome.AMBIGUOUS);
            assertThat(verdict.reason()).isEqualTo(GeocodeDecision.Reason.LOW_PRECISION);
            assertThat(verdict.chosen()).isNotNull();
        }

        @Test
        @DisplayName("two equally trusted streets kilometres apart need a person")
        void twoPlaces() {
            GeocodeDecision.Verdict verdict = GeocodeDecision.decide(GeocodeResult.found("NOMINATIM", List.of(
                    candidate("-12.0897", "-76.9714", GeoPrecision.STREET, "0.70"),
                    candidate("-2.1700", "-79.9200", GeoPrecision.STREET, "0.68"))));

            assertThat(verdict.outcome()).isEqualTo(GeocodeDecision.Outcome.AMBIGUOUS);
            assertThat(verdict.reason()).isEqualTo(GeocodeDecision.Reason.MULTIPLE_MATCHES);
            assertThat(verdict.candidateCount()).isEqualTo(2);
        }

        @Test
        @DisplayName("the same place described twice, or a far weaker rival, does not block the match")
        void harmlessRivals() {
            GeocodeDecision.Verdict samePlace = GeocodeDecision.decide(GeocodeResult.found("NOMINATIM", List.of(
                    candidate("-12.0897", "-76.9714", GeoPrecision.ADDRESS, "0.80"),
                    candidate("-12.0899", "-76.9716", GeoPrecision.STREET, "0.78"))));
            GeocodeDecision.Verdict weakRival = GeocodeDecision.decide(GeocodeResult.found("NOMINATIM", List.of(
                    candidate("-12.0897", "-76.9714", GeoPrecision.ADDRESS, "0.80"),
                    candidate("-2.1700", "-79.9200", GeoPrecision.STREET, "0.60"))));
            GeocodeDecision.Verdict coarseRival = GeocodeDecision.decide(GeocodeResult.found("NOMINATIM", List.of(
                    candidate("-12.0897", "-76.9714", GeoPrecision.ADDRESS, "0.80"),
                    candidate("-12.1450", "-76.9910", GeoPrecision.LOCALITY, "0.79"))));

            assertThat(samePlace.outcome()).isEqualTo(GeocodeDecision.Outcome.GEOCODED);
            assertThat(weakRival.outcome()).isEqualTo(GeocodeDecision.Outcome.GEOCODED);
            assertThat(coarseRival.outcome()).isEqualTo(GeocodeDecision.Outcome.GEOCODED);
        }

        @Test
        @DisplayName("no match and no provider are both failures, told apart by the reason")
        void failures() {
            assertThat(GeocodeDecision.decide(GeocodeResult.notFound("NOMINATIM")).reason())
                    .isEqualTo(GeocodeDecision.Reason.NOT_FOUND);
            assertThat(GeocodeDecision.decide(GeocodeResult.unavailable("NOMINATIM")).reason())
                    .isEqualTo(GeocodeDecision.Reason.PROVIDER_UNAVAILABLE);
            assertThat(GeocodeDecision.decide(GeocodeResult.unavailable("NOMINATIM")).outcome())
                    .isEqualTo(GeocodeDecision.Outcome.FAILED);
        }
    }

    @Nested
    @DisplayName("the provenance a location carries (V79)")
    class Provenance {

        private final UUID company = UUID.randomUUID();
        private final OffsetDateTime now = OffsetDateTime.parse("2026-11-30T10:00:00Z");

        private Location location(String lat, String lon) {
            return new Location(company, "LOC-1", "Store", LocationType.STORE, "Av. Uno 1", null, null, null, null,
                    "PE", "America/Lima", lat == null ? null : new BigDecimal(lat),
                    lon == null ? null : new BigDecimal(lon), null, 10, null, null, null);
        }

        private void move(Location location, String lat, String lon) {
            location.applyChanges(location.code(), location.name(), location.type(), location.address(), null, null,
                    null, null, location.country(), location.timeZone(), lat == null ? null : new BigDecimal(lat),
                    lon == null ? null : new BigDecimal(lon), null, 10, null, null, null);
        }

        @Test
        @DisplayName("a point created by hand is MANUAL; a place with no point has no provenance")
        void createdByHand() {
            assertThat(location("-12.05", "-77.04").geoSource()).isEqualTo(GeoSource.MANUAL);
            assertThat(location(null, null).geoSource()).isNull();
        }

        @Test
        @DisplayName("a geocoded point carries its precision and time; moving it by hand makes it MANUAL again")
        void geocodedThenMoved() {
            Location location = location(null, null);
            location.applyGeocodedPoint(new BigDecimal("-12.0897"), new BigDecimal("-76.9714"), GeoPrecision.STREET,
                    now, null);

            assertThat(location.geoSource()).isEqualTo(GeoSource.GEOCODED);
            assertThat(location.geoPrecision()).isEqualTo(GeoPrecision.STREET);
            assertThat(location.geocodedAt()).isEqualTo(now);

            move(location, "-12.0900", "-76.9700");

            assertThat(location.geoSource()).isEqualTo(GeoSource.MANUAL);
            assertThat(location.geoPrecision()).isNull();
            assertThat(location.geocodedAt()).isNull();
        }

        @Test
        @DisplayName("an edit that leaves the point where it was keeps its provenance, whatever the scale")
        void unchangedPointKeepsProvenance() {
            Location location = location(null, null);
            location.applyGeocodedPoint(new BigDecimal("-12.0897"), new BigDecimal("-76.9714"), GeoPrecision.ADDRESS,
                    now, null);

            move(location, "-12.089700", "-76.971400");

            assertThat(location.geoSource()).isEqualTo(GeoSource.GEOCODED);
            assertThat(location.geoPrecision()).isEqualTo(GeoPrecision.ADDRESS);
        }

        @Test
        @DisplayName("clearing the point clears its provenance - the database refuses provenance of nothing")
        void clearedPoint() {
            Location location = location("-12.05", "-77.04");

            move(location, null, null);

            assertThat(location.geoSource()).isNull();
        }

        @Test
        @DisplayName("a form that picked a candidate says so; MANUAL never carries a precision")
        void recordedByTheForm() {
            Location location = location("-12.05", "-77.04");

            location.recordCoordinateProvenance(GeoSource.GEOCODED, GeoPrecision.ADDRESS, now);
            assertThat(location.geoSource()).isEqualTo(GeoSource.GEOCODED);
            assertThat(location.geocodedAt()).isEqualTo(now);

            location.recordCoordinateProvenance(GeoSource.MANUAL, GeoPrecision.ADDRESS, now);
            assertThat(location.geoPrecision()).isNull();
            assertThat(location.geocodedAt()).isNull();

            Location none = location(null, null);
            none.recordCoordinateProvenance(GeoSource.GEOCODED, GeoPrecision.ADDRESS, now);
            assertThat(none.geoSource()).isNull();
        }
    }
}
