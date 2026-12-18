package com.ebim.tms.appointments.application.port;

import com.ebim.tms.appointments.domain.ResourceBlockedSlot;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where the closures of a door are kept. Implemented in {@code infrastructure} over the JPA repository,
 * with its method names.
 */
public interface ResourceBlockedSlotStorePort {

    /**
     * Closures overlapping a window, half-open on both sides like {@code tstzrange}'s {@code &&}: a
     * booking that ends exactly when a closure begins does not overlap it.
     */
    List<ResourceBlockedSlot> findOverlapping(UUID companyId, UUID resourceId, OffsetDateTime windowStart,
            OffsetDateTime windowEnd);

    List<ResourceBlockedSlot> findByCompanyIdAndResourceIdAndEndsAtAfterOrderByStartsAtAsc(
            UUID companyId, UUID resourceId, OffsetDateTime after);

    Optional<ResourceBlockedSlot> findByIdAndCompanyIdAndResourceId(UUID id, UUID companyId, UUID resourceId);

    ResourceBlockedSlot saveAndFlush(ResourceBlockedSlot slot);

    void delete(ResourceBlockedSlot slot);

    void flush();
}
