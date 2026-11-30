package com.ebim.tms.shared.geocoding;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.ObjectMapper;

/**
 * Chooses the one {@link GeocodingPort} this deployment runs with, the way
 * {@code EvidenceStorageConfig} chooses evidence storage: a switch on a property, one bean.
 *
 * <p>Adding Google or HERE is one more {@link GeocodingProperties.Provider} constant, one more
 * adapter class and one more arm here. No caller of the port changes.
 */
@Configuration
@EnableConfigurationProperties(GeocodingProperties.class)
public class GeocodingConfig {

    private static final Logger log = LoggerFactory.getLogger(GeocodingConfig.class);

    @Bean
    public GeocodingPort geocodingPort(GeocodingProperties properties, ObjectMapper objectMapper) {
        return switch (properties.provider()) {
            case NOMINATIM -> {
                GeocodingProperties.Nominatim settings = properties.nominatim();
                URI url = URI.create(settings.baseUrl());
                if (!"https".equals(url.getScheme()) && !"http".equals(url.getScheme())) {
                    throw new IllegalStateException("tms.geocoding.nominatim.base-url must be an http(s) URL.");
                }
                log.info("Geocoding: NOMINATIM at {} (one request every {} at most, timeout {})",
                        url.getHost(), settings.minInterval(), settings.timeout());
                yield new NominatimGeocodingAdapter(settings, HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(5))
                        .followRedirects(HttpClient.Redirect.NORMAL)
                        .build(), objectMapper);
            }
            case NONE -> {
                log.info("Geocoding: NONE. Locations are placed by hand; set tms.geocoding.provider to enable it.");
                yield new DisabledGeocodingAdapter();
            }
        };
    }
}
