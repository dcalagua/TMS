package com.ebim.tms.integration.infrastructure.connector;

import com.ebim.tms.integration.application.port.OrderConnectorEventStorePort;
import com.ebim.tms.integration.domain.connector.ConnectorEventStatus;
import com.ebim.tms.integration.domain.connector.OrderConnectorEvent;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.persistence.SpringDataPages;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

/** {@link OrderConnectorEventStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class OrderConnectorEventStoreAdapter implements OrderConnectorEventStorePort {

    private final OrderConnectorEventRepository events;

    public OrderConnectorEventStoreAdapter(OrderConnectorEventRepository events) {
        this.events = events;
    }

    @Override
    public Optional<OrderConnectorEvent> findByIdAndCompanyId(UUID id, UUID companyId) {
        return events.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public boolean existsByCompanyIdAndConnectorIdAndTopicAndExternalIdAndPayloadHash(UUID companyId,
            UUID connectorId, String topic, String externalId, String payloadHash) {
        return events.existsByCompanyIdAndConnectorIdAndTopicAndExternalIdAndPayloadHash(companyId, connectorId,
                topic, externalId, payloadHash);
    }

    @Override
    public OrderConnectorEvent saveAndFlush(OrderConnectorEvent event) {
        return events.saveAndFlush(event);
    }

    @Override
    public Optional<OffsetDateTime> latestAppliedSourceUpdate(UUID companyId, UUID connectorId, String externalId,
            Collection<ConnectorEventStatus> applied) {
        return events.latestAppliedSourceUpdate(companyId, connectorId, externalId, applied);
    }

    @Override
    public Optional<OrderConnectorEvent> findFirstByCompanyIdAndOrderIdOrderByReceivedAtDesc(UUID companyId,
            UUID orderId) {
        return events.findFirstByCompanyIdAndOrderIdOrderByReceivedAtDesc(companyId, orderId);
    }

    @Override
    public List<OrderConnectorEvent> pendingRegistrationWriteBack(UUID companyId, UUID connectorId, int limit) {
        return events.pendingRegistrationWriteBack(companyId, connectorId, PageRequest.of(0, limit));
    }

    @Override
    public List<OrderConnectorEvent> pendingDeliveryWriteBack(UUID companyId, UUID connectorId, int limit) {
        return events.pendingDeliveryWriteBack(companyId, connectorId, PageRequest.of(0, limit));
    }

    @Override
    public PageResponse<OrderConnectorEvent> findPage(UUID companyId, UUID connectorId, ConnectorEventStatus status,
            List<SortTerm> order, int page, int size) {
        PageRequest request = SpringDataPages.request(page, size, order);
        Page<OrderConnectorEvent> found = status == null
                ? events.findByCompanyIdAndConnectorId(companyId, connectorId, request)
                : events.findByCompanyIdAndConnectorIdAndStatus(companyId, connectorId, status, request);
        return SpringDataPages.response(found, page, size);
    }
}
