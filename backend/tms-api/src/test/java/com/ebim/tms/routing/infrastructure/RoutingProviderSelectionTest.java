package com.ebim.tms.routing.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.ebim.tms.routing.application.RoutingConfig;
import com.ebim.tms.shared.geocoding.DisabledGeocodingAdapter;
import com.ebim.tms.shared.geocoding.GeocodingConfig;
import com.ebim.tms.shared.geocoding.GeocodingPort;
import com.ebim.tms.shared.geocoding.NominatimGeocodingAdapter;
import java.time.Clock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Which adapters exist for which configuration (ADR-010 addendum). The default must be today's
 * behaviour: no road adapter bean and a geocoder that asks nobody.
 */
class RoutingProviderSelectionTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(RoutingConfig.class, OsrmRoutingProvider.class, GeocodingConfig.class)
            .withBean(ObjectMapper.class, () -> JsonMapper.builder().build())
            .withBean(Clock.class, Clock::systemUTC);

    @Test
    @DisplayName("by default there is no road adapter and geocoding is NONE")
    void defaults() {
        runner.run(context -> {
            assertThat(context).doesNotHaveBean(OsrmRoutingProvider.class);
            assertThat(context.getBean(GeocodingPort.class)).isInstanceOf(DisabledGeocodingAdapter.class);
        });
        runner.withPropertyValues("tms.routing.provider=GEODESIC").run(context ->
                assertThat(context).doesNotHaveBean(OsrmRoutingProvider.class));
    }

    @Test
    @DisplayName("provider=OSRM adds the OSRM adapter; geocoding=NOMINATIM selects Nominatim")
    void enabled() {
        runner.withPropertyValues("tms.routing.provider=OSRM", "tms.routing.osrm.base-url=http://osrm:5000",
                        "tms.geocoding.provider=NOMINATIM")
                .run(context -> {
                    assertThat(context).hasSingleBean(OsrmRoutingProvider.class);
                    assertThat(context.getBean(OsrmRoutingProvider.class).name()).isEqualTo("OSRM_DRIVING");
                    assertThat(context.getBean(OsrmRoutingProvider.class).isAvailable()).isTrue();
                    assertThat(context.getBean(GeocodingPort.class)).isInstanceOf(NominatimGeocodingAdapter.class);
                });
    }
}
