package com.ebim.tms.masterdata.application.port;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * The stops of route templates, for reading only: they are written through {@code Route.replaceStops},
 * cascaded from the route.
 */
public interface RouteStopStorePort {

    /** How many stops each of these routes has, in one {@code GROUP BY} - never one count per route. */
    Map<UUID, Long> countByRouteIds(Collection<UUID> routeIds);
}
