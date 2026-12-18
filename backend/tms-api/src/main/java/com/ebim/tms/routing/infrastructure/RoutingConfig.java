package com.ebim.tms.routing.infrastructure;

import com.ebim.tms.routing.application.RoutingProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Registers {@link RoutingProperties} and the road adapters' settings.
 *
 * <p>No bean selection, for {@code TrackingConfig}'s reason: the adapter chain is assembled from
 * whatever {@link com.ebim.tms.routing.application.port.RoutingProviderPort} beans exist. With
 * {@code tms.routing.provider=GEODESIC} (the default) that is the local estimator alone; with
 * {@code OSRM} the {@code @ConditionalOnProperty} {@code OsrmRoutingProvider} joins it ahead of the
 * fallback (ADR-010 addendum). A Google or HERE adapter arrives the same way and needs no change here
 * beyond registering its own properties.
 */
@Configuration
@EnableConfigurationProperties({RoutingProperties.class, OsrmRoutingProperties.class})
public class RoutingConfig {
}
