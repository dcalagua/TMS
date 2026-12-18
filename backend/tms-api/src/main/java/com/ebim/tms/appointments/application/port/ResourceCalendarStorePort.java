package com.ebim.tms.appointments.application.port;

import com.ebim.tms.appointments.domain.ResourceCalendarEntry;
import java.util.List;
import java.util.UUID;

/**
 * Where the opening hours of a door are kept, by weekday. Implemented in {@code infrastructure} over the
 * JPA repository, with its method names.
 */
public interface ResourceCalendarStorePort {

    List<ResourceCalendarEntry> findByCompanyIdAndResourceIdOrderByDayOfWeekAsc(UUID companyId, UUID resourceId);

    /** Every weekday of one door, before its week is written again. */
    void deleteByResourceId(UUID resourceId);

    ResourceCalendarEntry save(ResourceCalendarEntry entry);

    void flush();
}
