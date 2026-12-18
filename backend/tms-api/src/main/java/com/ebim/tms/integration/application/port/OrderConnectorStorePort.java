package com.ebim.tms.integration.application.port;

import com.ebim.tms.integration.domain.connector.OrderConnector;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The connectors of a company ({@code tms.order_connector}, V87). Every finder names the company. Implemented
 * in {@code infrastructure} over the JPA repository, with the repository's method names. The one cross-tenant
 * read - which company a webhook URL belongs to - is {@link OrderConnectorDirectoryPort}, not here.
 */
public interface OrderConnectorStorePort {

    List<OrderConnector> findByCompanyIdOrderByNameAsc(UUID companyId);

    Optional<OrderConnector> findByIdAndCompanyId(UUID id, UUID companyId);

    boolean existsByCompanyIdAndName(UUID companyId, String name);

    boolean existsByCompanyIdAndNameAndIdNot(UUID companyId, String name, UUID id);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    OrderConnector saveAndFlush(OrderConnector connector);

    /**
     * What one poll leaves behind: the cursor it reached (kept when null), when the next is due and what went
     * wrong, if anything. A statement of its own rather than an entity save, so a person editing the connector
     * at that moment does not get an optimistic-lock failure from a machine.
     */
    int recordPoll(UUID id, UUID companyId, String cursor, OffsetDateTime nextPollAt, OffsetDateTime polledAt,
            String error);

    /** Stamps the connector's last event time, as a statement of its own for the same reason. */
    int touchLastEvent(UUID id, UUID companyId, OffsetDateTime at);
}
