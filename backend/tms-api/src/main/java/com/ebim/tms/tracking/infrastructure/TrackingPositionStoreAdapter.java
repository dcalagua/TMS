package com.ebim.tms.tracking.infrastructure;

import com.ebim.tms.tracking.application.port.TrackingPositionStorePort;
import com.ebim.tms.tracking.domain.TrackingPosition;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;

/**
 * {@link TrackingPositionStorePort} over Spring Data, as a pass-through (see
 * {@link GpsConnectionStoreAdapter} for why). The only translation is Spring Data's own vocabulary
 * - the {@link Limit} and the watermark projection - which stays on this side of the port.
 */
@Component
public class TrackingPositionStoreAdapter implements TrackingPositionStorePort {

    private final TrackingPositionRepository positions;

    public TrackingPositionStoreAdapter(TrackingPositionRepository positions) {
        this.positions = positions;
    }

    @Override
    public List<TrackingPosition> saveAll(List<TrackingPosition> toSave) {
        return positions.saveAll(toSave);
    }

    @Override
    public List<OffsetDateTime> findInstantsBetween(UUID companyId, UUID tripId, String provider,
            OffsetDateTime from, OffsetDateTime to) {
        return positions.findInstantsBetween(companyId, tripId, provider, from, to);
    }

    @Override
    public List<FeedWatermark> findWatermarks(UUID companyId, Collection<UUID> tripIds, String provider) {
        return positions.findWatermarks(companyId, tripIds, provider).stream()
                .map(row -> new FeedWatermark(row.getTripId(), row.getProvider(), row.getLatest()))
                .toList();
    }

    @Override
    public List<TrackingPosition> findLatestForTrip(UUID companyId, UUID tripId, int limit) {
        return positions.findByCompanyIdAndTripIdOrderByOccurredAtDesc(companyId, tripId, Limit.of(limit));
    }
}
