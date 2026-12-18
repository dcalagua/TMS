package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.application.port.ExternalDispatchStorePort;
import com.ebim.tms.planning.domain.ExternalDispatch;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link ExternalDispatchStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class ExternalDispatchStoreAdapter implements ExternalDispatchStorePort {

    private final ExternalDispatchRepository dispatches;

    public ExternalDispatchStoreAdapter(ExternalDispatchRepository dispatches) {
        this.dispatches = dispatches;
    }

    @Override
    public Optional<ExternalDispatch> findByCompanyIdAndSourceSystemAndDispatchReferenceAndRevision(UUID companyId,
            String sourceSystem, String dispatchReference, int revision) {
        return dispatches.findByCompanyIdAndSourceSystemAndDispatchReferenceAndRevision(companyId, sourceSystem,
                dispatchReference, revision);
    }

    @Override
    public Optional<ExternalDispatch> findByCompanyIdAndSourceSystemAndDispatchReferenceAndSupersededAtIsNull(
            UUID companyId, String sourceSystem, String dispatchReference) {
        return dispatches.findByCompanyIdAndSourceSystemAndDispatchReferenceAndSupersededAtIsNull(companyId,
                sourceSystem, dispatchReference);
    }

    @Override
    public List<ExternalDispatch> findByCompanyIdAndTripIdOrderByReceivedAtDesc(UUID companyId, UUID tripId) {
        return dispatches.findByCompanyIdAndTripIdOrderByReceivedAtDesc(companyId, tripId);
    }

    @Override
    public Optional<ExternalDispatch> findByIdAndCompanyId(UUID id, UUID companyId) {
        return dispatches.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public List<ExternalDispatch> findCurrentByTripIds(UUID companyId, Collection<UUID> tripIds) {
        return dispatches.findCurrentByTripIds(companyId, tripIds);
    }

    @Override
    public List<ExternalDispatch> findCurrentUnmatchedSince(UUID companyId, java.time.OffsetDateTime since) {
        return dispatches.findCurrentUnmatchedSince(companyId, since);
    }

    @Override
    public ExternalDispatch saveAndFlush(ExternalDispatch entity) {
        return dispatches.saveAndFlush(entity);
    }
}
