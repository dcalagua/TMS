package com.ebim.tms.appointments.infrastructure;

import com.ebim.tms.appointments.application.port.ResourceCalendarStorePort;
import com.ebim.tms.appointments.domain.ResourceCalendarEntry;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link ResourceCalendarStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class ResourceCalendarStoreAdapter implements ResourceCalendarStorePort {

    private final ResourceCalendarRepository calendar;

    public ResourceCalendarStoreAdapter(ResourceCalendarRepository calendar) {
        this.calendar = calendar;
    }

    @Override
    public List<ResourceCalendarEntry> findByCompanyIdAndResourceIdOrderByDayOfWeekAsc(UUID companyId,
            UUID resourceId) {
        return calendar.findByCompanyIdAndResourceIdOrderByDayOfWeekAsc(companyId, resourceId);
    }

    @Override
    public void deleteByResourceId(UUID resourceId) {
        calendar.deleteByResourceId(resourceId);
    }

    @Override
    public ResourceCalendarEntry save(ResourceCalendarEntry entry) {
        return calendar.save(entry);
    }

    @Override
    public void flush() {
        calendar.flush();
    }
}
