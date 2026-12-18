package com.ebim.tms.integration.infrastructure.connector;

import com.ebim.tms.integration.application.port.OrderConnectorStorePort;
import com.ebim.tms.integration.domain.connector.OrderConnector;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link OrderConnectorStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class OrderConnectorStoreAdapter implements OrderConnectorStorePort {

    private final OrderConnectorRepository connectors;

    public OrderConnectorStoreAdapter(OrderConnectorRepository connectors) {
        this.connectors = connectors;
    }

    @Override
    public List<OrderConnector> findByCompanyIdOrderByNameAsc(UUID companyId) {
        return connectors.findByCompanyIdOrderByNameAsc(companyId);
    }

    @Override
    public Optional<OrderConnector> findByIdAndCompanyId(UUID id, UUID companyId) {
        return connectors.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public boolean existsByCompanyIdAndName(UUID companyId, String name) {
        return connectors.existsByCompanyIdAndName(companyId, name);
    }

    @Override
    public boolean existsByCompanyIdAndNameAndIdNot(UUID companyId, String name, UUID id) {
        return connectors.existsByCompanyIdAndNameAndIdNot(companyId, name, id);
    }

    @Override
    public OrderConnector saveAndFlush(OrderConnector connector) {
        return connectors.saveAndFlush(connector);
    }

    @Override
    public int recordPoll(UUID id, UUID companyId, String cursor, OffsetDateTime nextPollAt, OffsetDateTime polledAt,
            String error) {
        return connectors.recordPoll(id, companyId, cursor, nextPollAt, polledAt, error);
    }

    @Override
    public int touchLastEvent(UUID id, UUID companyId, OffsetDateTime at) {
        return connectors.touchLastEvent(id, companyId, at);
    }
}
