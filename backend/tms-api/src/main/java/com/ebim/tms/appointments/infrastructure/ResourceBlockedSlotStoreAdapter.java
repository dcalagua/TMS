package com.ebim.tms.appointments.infrastructure;

import com.ebim.tms.appointments.application.port.ResourceBlockedSlotStorePort;
import com.ebim.tms.appointments.domain.ResourceBlockedSlot;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link ResourceBlockedSlotStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class ResourceBlockedSlotStoreAdapter implements ResourceBlockedSlotStorePort {

    private final ResourceBlockedSlotRepository closures;

    public ResourceBlockedSlotStoreAdapter(ResourceBlockedSlotRepository closures) {
        this.closures = closures;
    }

    @Override
    public List<ResourceBlockedSlot> findOverlapping(UUID companyId, UUID resourceId, OffsetDateTime windowStart,
            OffsetDateTime windowEnd) {
        return closures.findOverlapping(companyId, resourceId, windowStart, windowEnd);
    }

    @Override
    public List<ResourceBlockedSlot> findByCompanyIdAndResourceIdAndEndsAtAfterOrderByStartsAtAsc(
            UUID companyId, UUID resourceId, OffsetDateTime after) {
        return closures.findByCompanyIdAndResourceIdAndEndsAtAfterOrderByStartsAtAsc(companyId, resourceId, after);
    }

    @Override
    public Optional<ResourceBlockedSlot> findByIdAndCompanyIdAndResourceId(UUID id, UUID companyId, UUID resourceId) {
        return closures.findByIdAndCompanyIdAndResourceId(id, companyId, resourceId);
    }

    @Override
    public ResourceBlockedSlot saveAndFlush(ResourceBlockedSlot slot) {
        return closures.saveAndFlush(slot);
    }

    @Override
    public void delete(ResourceBlockedSlot slot) {
        closures.delete(slot);
    }

    @Override
    public void flush() {
        closures.flush();
    }
}
