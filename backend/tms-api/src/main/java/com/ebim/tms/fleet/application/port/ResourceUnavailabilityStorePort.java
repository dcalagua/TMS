package com.ebim.tms.fleet.application.port;

import com.ebim.tms.fleet.domain.ResourceUnavailability;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where vehicle and driver unavailabilities are kept. Implemented in {@code infrastructure} over the JPA
 * repository; the method names are the repository's on purpose, so the query each one runs is obvious from
 * the call site.
 */
public interface ResourceUnavailabilityStorePort {

    List<ResourceUnavailability> findByCompanyIdAndDriverIdOrderByStartsAtDesc(UUID companyId, UUID driverId);

    List<ResourceUnavailability> findByCompanyIdAndVehicleIdOrderByStartsAtDesc(UUID companyId, UUID vehicleId);

    Optional<ResourceUnavailability> findByIdAndCompanyId(UUID id, UUID companyId);

    /**
     * The blocks covering an instant for either of two resources, in one round trip.
     *
     * <p>One query rather than two because it answers one question - "can this shipment leave" -
     * and two queries would let a caller forget the second. The half-open comparison matches
     * {@code tstzrange(starts_at, ends_at)} exactly: a block ending at 10:00 does not cover 10:00.
     */
    List<ResourceUnavailability> findCovering(UUID companyId, UUID vehicleId, UUID driverId, OffsetDateTime at);

    /**
     * Whether anything blocks these resources over a window - the question planning asks about a
     * whole day, as against {@link #findCovering}'s single instant. Overlap, not containment: a
     * two-hour workshop slot in the middle of a shift blocks the shift.
     */
    List<ResourceUnavailability> findOverlapping(UUID companyId, UUID vehicleId, UUID driverId, OffsetDateTime from,
            OffsetDateTime until);

    /**
     * Every block of these vehicles or drivers that overlaps {@code [from, until]} - the batched
     * form of {@link #findCovering} (workstream E2). The caller narrows each row to its own instant
     * with {@link ResourceUnavailability#coversInstant}; the window only keeps the read small.
     * Empty collections are passed as a single impossible id, never as an empty IN list.
     */
    List<ResourceUnavailability> findOverlappingAny(UUID companyId, Collection<UUID> vehicleIds,
            Collection<UUID> driverIds, OffsetDateTime from, OffsetDateTime until);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    ResourceUnavailability saveAndFlush(ResourceUnavailability entity);

    void delete(ResourceUnavailability entity);
}
