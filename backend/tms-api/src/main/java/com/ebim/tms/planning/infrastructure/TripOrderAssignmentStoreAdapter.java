package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.application.port.TripOrderAssignmentStorePort;
import com.ebim.tms.planning.domain.AssignmentStatus;
import com.ebim.tms.planning.domain.TripOrderAssignment;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link TripOrderAssignmentStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class TripOrderAssignmentStoreAdapter implements TripOrderAssignmentStorePort {

    private final TripOrderAssignmentRepository assignments;

    public TripOrderAssignmentStoreAdapter(TripOrderAssignmentRepository assignments) {
        this.assignments = assignments;
    }

    @Override
    public List<RunOrderCount> countByPlanningRunIds(Collection<UUID> runIds, AssignmentStatus status) {
        return assignments.countByPlanningRunIds(runIds, status);
    }

    @Override
    public boolean existsWholeOnFinishedTrip(UUID orderId) {
        return assignments.existsWholeOnFinishedTrip(orderId);
    }

    @Override
    public List<TripOrderAssignment> findByCompanyIdAndTripIdInAndStatus(UUID companyId, Collection<UUID> tripIds,
            AssignmentStatus status) {
        return assignments.findByCompanyIdAndTripIdInAndStatus(companyId, tripIds, status);
    }

    @Override
    public Optional<TripOrderAssignment> findByOrderIdAndStatusAndWholeOrderTrue(UUID orderId,
            AssignmentStatus status) {
        return assignments.findByOrderIdAndStatusAndWholeOrderTrue(orderId, status);
    }

    @Override
    public List<TripOrderAssignment> findByOrderIdOrderByAssignedAtDesc(UUID orderId) {
        return assignments.findByOrderIdOrderByAssignedAtDesc(orderId);
    }

    @Override
    public Optional<TripOrderAssignment> findByTripIdAndOrderIdAndStatus(UUID tripId, UUID orderId,
            AssignmentStatus status) {
        return assignments.findByTripIdAndOrderIdAndStatus(tripId, orderId, status);
    }

    @Override
    public List<TripOrderAssignment> findByTripIdAndStatusOrderByAssignedAtAsc(UUID tripId, AssignmentStatus status) {
        return assignments.findByTripIdAndStatusOrderByAssignedAtAsc(tripId, status);
    }

    @Override
    public List<UUID> findOrdersWithOtherOpenCarrier(Collection<UUID> orderIds, UUID companyId, UUID excludedTripId,
            AssignmentStatus status, Collection<com.ebim.tms.planning.domain.TripStatus> openStatuses) {
        return assignments.findOrdersWithOtherOpenCarrier(orderIds, companyId, excludedTripId, status, openStatuses);
    }

    @Override
    public TripLoad loadByTripId(UUID tripId, AssignmentStatus status) {
        return assignments.loadByTripId(tripId, status);
    }

    @Override
    public List<TripLoadRow> loadByTripIds(Collection<UUID> tripIds, AssignmentStatus status) {
        return assignments.loadByTripIds(tripIds, status);
    }

    @Override
    public TripOrderAssignment saveAndFlush(TripOrderAssignment entity) {
        return assignments.saveAndFlush(entity);
    }
}
