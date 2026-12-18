package com.ebim.tms.integration.application.port;

import com.ebim.tms.integration.domain.connector.ConnectorEventStatus;
import com.ebim.tms.integration.domain.connector.OrderConnectorEvent;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The event log of the order connectors ({@code tms.order_connector_event}, V87). Every finder names the
 * company. Implemented in {@code infrastructure} over the JPA repository, with the repository's method names.
 */
public interface OrderConnectorEventStorePort {

    Optional<OrderConnectorEvent> findByIdAndCompanyId(UUID id, UUID companyId);

    boolean existsByCompanyIdAndConnectorIdAndTopicAndExternalIdAndPayloadHash(UUID companyId, UUID connectorId,
            String topic, String externalId, String payloadHash);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    OrderConnectorEvent saveAndFlush(OrderConnectorEvent event);

    /**
     * The newest platform timestamp already applied to this external order: an event older than it is a stale
     * delivery and must not roll the order back.
     */
    Optional<OffsetDateTime> latestAppliedSourceUpdate(UUID companyId, UUID connectorId, String externalId,
            Collection<ConnectorEventStatus> applied);

    /** Where an order came from: the newest event that produced or touched it. */
    Optional<OrderConnectorEvent> findFirstByCompanyIdAndOrderIdOrderByReceivedAtDesc(UUID companyId, UUID orderId);

    /** The write-back's work list: at most {@code limit} created orders not yet told to the source, oldest first. */
    List<OrderConnectorEvent> pendingRegistrationWriteBack(UUID companyId, UUID connectorId, int limit);

    /** At most {@code limit} created orders already announced whose delivery has not been, oldest first. */
    List<OrderConnectorEvent> pendingDeliveryWriteBack(UUID companyId, UUID connectorId, int limit);

    /**
     * One page of a connector's events, in the order given; only those in {@code status} when it is not null
     * (the caller has already checked the connector is the company's).
     */
    PageResponse<OrderConnectorEvent> findPage(UUID companyId, UUID connectorId, ConnectorEventStatus status,
            List<SortTerm> order, int page, int size);
}
