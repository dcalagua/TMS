package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.application.port.WarehouseMilestoneStorePort;
import com.ebim.tms.planning.domain.WarehouseMilestone;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link WarehouseMilestoneStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class WarehouseMilestoneStoreAdapter implements WarehouseMilestoneStorePort {

    private final WarehouseMilestoneRepository milestones;

    public WarehouseMilestoneStoreAdapter(WarehouseMilestoneRepository milestones) {
        this.milestones = milestones;
    }

    @Override
    public boolean existsByCompanyIdAndSourceSystemAndEventId(UUID companyId, String sourceSystem, String eventId) {
        return milestones.existsByCompanyIdAndSourceSystemAndEventId(companyId, sourceSystem, eventId);
    }

    @Override
    public List<WarehouseMilestone> findByCompanyIdAndTripIdOrderByOccurredAtAsc(UUID companyId, UUID tripId) {
        return milestones.findByCompanyIdAndTripIdOrderByOccurredAtAsc(companyId, tripId);
    }

    @Override
    public WarehouseMilestone saveAndFlush(WarehouseMilestone entity) {
        return milestones.saveAndFlush(entity);
    }
}
