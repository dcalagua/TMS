package com.ebim.tms.shared.reference;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Where the trips are, read from the tracking module's own table (ADR-033), for a module that
 * owns the trips and not the positions - planning's live fleet map and its demo simulator.
 *
 * <p>Read-only and informative. ADR-007's rule is the whole contract: a position informs a person
 * and never moves a lifecycle, so nothing that calls this may derive a status from what it returns.
 */
public interface LatestPositionPort {

    /**
     * The newest position of each trip that has one. A trip with none is absent from the map,
     * never present with a null. One index probe per trip ({@code ix_tracking_position_trip_recent}).
     */
    Map<UUID, ReportedPosition> latestByTrip(UUID companyId, Collection<UUID> tripIds);

    /** The trip's most recent positions, oldest first, at most {@code limit}. */
    List<ReportedPosition> recentTrack(UUID companyId, UUID tripId, int limit);

    /**
     * Kilometres each trip was driven, as its retained positions draw them: the great-circle sum of
     * consecutive positions, ignoring jitter under {@code 15 m}. A trip with fewer than two positions
     * is absent - "no figure", never zero (the driver scorecard, ADR-041 section 2). An estimate: a
     * straight line between two fixes is shorter than the road between them.
     */
    Map<UUID, java.math.BigDecimal> drivenKmByTrip(UUID companyId, Collection<UUID> tripIds);

    /**
     * Since when each trip's vehicle has stayed within {@code radiusM} of its latest position (ADR-047, the
     * live map's «Detenido N min»), looking back at most {@code lookbackMinutes}. Trips without positions
     * are absent. A position informs and moves nothing (ADR-007).
     */
    default Map<UUID, java.time.OffsetDateTime> stationarySinceByTrip(UUID companyId, Collection<UUID> tripIds,
            int radiusM, int lookbackMinutes) {
        return Map.of();
    }
}
