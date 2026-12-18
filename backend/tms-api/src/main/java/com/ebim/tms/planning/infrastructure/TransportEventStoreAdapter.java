package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.application.port.TransportEventStorePort;
import com.ebim.tms.planning.domain.TransportEvent;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link TransportEventStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class TransportEventStoreAdapter implements TransportEventStorePort {

    private final TransportEventRepository events;

    public TransportEventStoreAdapter(TransportEventRepository events) {
        this.events = events;
    }

    @Override
    public List<TransportEvent> findByCompanyIdAndTripIdOrderByEventTimeAscRecordedAtAsc(UUID companyId, UUID tripId) {
        return events.findByCompanyIdAndTripIdOrderByEventTimeAscRecordedAtAsc(companyId, tripId);
    }

    @Override
    public TransportEvent saveAndFlush(TransportEvent entity) {
        return events.saveAndFlush(entity);
    }
}
