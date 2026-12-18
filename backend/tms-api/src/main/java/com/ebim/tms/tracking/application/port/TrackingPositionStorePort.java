package com.ebim.tms.tracking.application.port;

import com.ebim.tms.tracking.domain.TrackingPosition;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Where vehicle positions are kept ({@code tms.tracking_position}). Implemented in
 * {@code infrastructure} over the JPA repository.
 */
public interface TrackingPositionStorePort {

    /** The newest position of each (trip, provider) feed: what the sampling rule compares against. */
    record FeedWatermark(UUID tripId, String provider, OffsetDateTime latest) {
    }

    /**
     * Stores the positions in one flush and answers them in the order given, so each generated id can
     * be handed back to the report that produced it.
     */
    List<TrackingPosition> saveAll(List<TrackingPosition> positions);

    /** The instants already stored for one feed of a trip between {@code from} and {@code to}, inclusive. */
    List<OffsetDateTime> findInstantsBetween(UUID companyId, UUID tripId, String provider, OffsetDateTime from,
            OffsetDateTime to);

    /** The newest position per trip for one provider, for the given trips of the company. */
    List<FeedWatermark> findWatermarks(UUID companyId, Collection<UUID> tripIds, String provider);

    /** The trip's latest positions, newest first, at most {@code limit} of them. */
    List<TrackingPosition> findLatestForTrip(UUID companyId, UUID tripId, int limit);
}
