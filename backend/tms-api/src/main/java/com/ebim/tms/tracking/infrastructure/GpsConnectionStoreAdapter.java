package com.ebim.tms.tracking.infrastructure;

import com.ebim.tms.tracking.application.port.GpsConnectionStorePort;
import com.ebim.tms.tracking.domain.GpsProviderConnection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * {@link GpsConnectionStorePort} over Spring Data. A pass-through on purpose: the queries, the flush,
 * the transaction and the exception translation are the repository's, exactly as when the services
 * called it themselves; what changed is that the application now sees an interface of its own (J-02).
 */
@Component
public class GpsConnectionStoreAdapter implements GpsConnectionStorePort {

    private final GpsProviderConnectionRepository connections;

    public GpsConnectionStoreAdapter(GpsProviderConnectionRepository connections) {
        this.connections = connections;
    }

    @Override
    public List<GpsProviderConnection> findByCompanyIdOrderByDisplayNameAsc(UUID companyId) {
        return connections.findByCompanyIdOrderByDisplayNameAsc(companyId);
    }

    @Override
    public Optional<GpsProviderConnection> findByIdAndCompanyId(UUID id, UUID companyId) {
        return connections.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public Optional<GpsProviderConnection> findWebhookTargetById(UUID id) {
        return connections.findWebhookTargetById(id);
    }

    @Override
    public boolean existsByCompanyIdAndDisplayNameIgnoreCase(UUID companyId, String displayName) {
        return connections.existsByCompanyIdAndDisplayNameIgnoreCase(companyId, displayName);
    }

    @Override
    public boolean existsByCompanyIdAndDisplayNameIgnoreCaseAndIdNot(UUID companyId, String displayName, UUID id) {
        return connections.existsByCompanyIdAndDisplayNameIgnoreCaseAndIdNot(companyId, displayName, id);
    }

    @Override
    public GpsProviderConnection saveAndFlush(GpsProviderConnection connection) {
        return connections.saveAndFlush(connection);
    }

    @Override
    public void delete(GpsProviderConnection connection) {
        connections.delete(connection);
    }
}
