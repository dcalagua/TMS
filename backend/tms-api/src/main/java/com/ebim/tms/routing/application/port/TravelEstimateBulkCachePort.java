package com.ebim.tms.routing.application.port;

import com.ebim.tms.shared.reference.RoutingPort;
import com.ebim.tms.shared.reference.TravelEstimate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * The matrix side of {@code tms.travel_estimate} (ADR-034 scale addendum): many legs read and
 * written in a few statements instead of one round trip each. Implemented in {@code infrastructure}
 * with plain JDBC. The leg-by-leg side is {@link TravelEstimateCachePort}.
 */
public interface TravelEstimateBulkCachePort {

    /**
     * The fresh cached answers for {@code legs} under {@code provider}, keyed by the asked leg. Legs
     * with no fresh row are simply absent. Every answer is marked as served from the cache.
     */
    Map<RoutingPort.Leg, TravelEstimate> findFresh(UUID companyId, String provider, Collection<RoutingPort.Leg> legs,
            OffsetDateTime now);

    /** Stores (or refreshes) every answer; a leg another instance stored first is refreshed, never duplicated. */
    void upsert(UUID companyId, Map<RoutingPort.Leg, TravelEstimate> answers, OffsetDateTime expiresAt);
}
