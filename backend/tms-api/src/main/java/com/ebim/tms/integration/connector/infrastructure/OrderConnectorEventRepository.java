package com.ebim.tms.integration.connector.infrastructure;

import com.ebim.tms.integration.connector.domain.ConnectorEventStatus;
import com.ebim.tms.integration.connector.domain.OrderConnectorEvent;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The event log of the order connectors (V88). Every finder names the company. */
public interface OrderConnectorEventRepository extends JpaRepository<OrderConnectorEvent, UUID> {

    Optional<OrderConnectorEvent> findByIdAndCompanyId(UUID id, UUID companyId);

    boolean existsByCompanyIdAndConnectorIdAndTopicAndExternalIdAndPayloadHash(UUID companyId, UUID connectorId,
            String topic, String externalId, String payloadHash);

    Page<OrderConnectorEvent> findByCompanyIdAndConnectorId(UUID companyId, UUID connectorId, Pageable pageable);

    Page<OrderConnectorEvent> findByCompanyIdAndConnectorIdAndStatus(UUID companyId, UUID connectorId,
            ConnectorEventStatus status, Pageable pageable);

    /**
     * The newest platform timestamp already applied to this external order: an event older than it is a
     * stale delivery (an out-of-order retry, or a capture replayed later) and must not roll the order
     * back.
     */
    @Query("""
            SELECT max(e.sourceUpdatedAt) FROM OrderConnectorEvent e
             WHERE e.companyId = :companyId AND e.connectorId = :connectorId AND e.externalId = :externalId
               AND e.status IN :applied
            """)
    Optional<OffsetDateTime> latestAppliedSourceUpdate(@Param("companyId") UUID companyId,
            @Param("connectorId") UUID connectorId, @Param("externalId") String externalId,
            @Param("applied") Collection<ConnectorEventStatus> applied);

    /** Where an order came from: the newest event that produced or touched it. */
    Optional<OrderConnectorEvent> findFirstByCompanyIdAndOrderIdOrderByReceivedAtDesc(UUID companyId, UUID orderId);

    /** The Odoo write-back's work list: created orders not yet told to Odoo, oldest first. */
    @Query("""
            SELECT e FROM OrderConnectorEvent e
             WHERE e.companyId = :companyId AND e.connectorId = :connectorId
               AND e.status = com.ebim.tms.integration.connector.domain.ConnectorEventStatus.CREATED
               AND e.orderId IS NOT NULL AND e.writtenBackAt IS NULL
             ORDER BY e.receivedAt ASC
            """)
    List<OrderConnectorEvent> pendingRegistrationWriteBack(@Param("companyId") UUID companyId,
            @Param("connectorId") UUID connectorId, Pageable limit);

    /** Created orders already announced to Odoo whose delivery has not been, oldest first. */
    @Query("""
            SELECT e FROM OrderConnectorEvent e
             WHERE e.companyId = :companyId AND e.connectorId = :connectorId
               AND e.status = com.ebim.tms.integration.connector.domain.ConnectorEventStatus.CREATED
               AND e.orderId IS NOT NULL AND e.writtenBackAt IS NOT NULL AND e.deliveredWrittenBackAt IS NULL
             ORDER BY e.receivedAt ASC
            """)
    List<OrderConnectorEvent> pendingDeliveryWriteBack(@Param("companyId") UUID companyId,
            @Param("connectorId") UUID connectorId, Pageable limit);
}
