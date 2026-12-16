package com.ebim.tms.routing.application.port;

import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.TravelEstimate;
import java.time.OffsetDateTime;

/**
 * The provider of last resort (ADR-010): the one that always answers, from the coordinates alone,
 * and marks its answer {@link com.ebim.tms.shared.reference.RoutingSource#FALLBACK}.
 *
 * <p>{@code RoutingService} holds it apart from the other {@link RoutingProviderPort}s and asks it
 * last. Its implementation, {@code infrastructure.LocalGeodesicRoutingProvider}, is in-process and
 * does no I/O, but it is still an implementation of a port and lives with the others (J-02).
 */
public interface FallbackRoutingProviderPort extends RoutingProviderPort {

    /**
     * The same estimate {@link #estimate} gives, stamped with an instant the caller already holds -
     * what a bulk matrix uses so a quarter of a million legs share one timestamp instead of carrying
     * one each (ADR-034 scale addendum). Never empty, never throws.
     */
    TravelEstimate estimateAt(GeoPoint origin, GeoPoint destination, OffsetDateTime stampedAt);
}
