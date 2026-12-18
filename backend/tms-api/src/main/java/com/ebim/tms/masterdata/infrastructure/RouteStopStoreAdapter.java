package com.ebim.tms.masterdata.infrastructure;

import com.ebim.tms.masterdata.application.port.RouteStopStorePort;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link RouteStopStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class RouteStopStoreAdapter implements RouteStopStorePort {

    private final RouteStopRepository stops;

    public RouteStopStoreAdapter(RouteStopRepository stops) {
        this.stops = stops;
    }

    @Override
    public Map<UUID, Long> countByRouteIds(Collection<UUID> routeIds) {
        Map<UUID, Long> counts = new HashMap<>();
        for (RouteStopRepository.RouteStopCount count : stops.countByRouteIds(routeIds)) {
            counts.put(count.getRouteId(), count.getStopCount());
        }
        return counts;
    }
}
