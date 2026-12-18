package com.ebim.tms.integration.application.port;

import com.ebim.tms.integration.domain.connector.OrderConnectorType;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The two cross-tenant statements of the order connectors (ADR-038), and nothing else. Implemented by
 * {@code OrderConnectorDirectory} in {@code infrastructure}, on the owner connection, precisely because there is
 * no company yet; neither returns a column that is not needed to find one.
 */
public interface OrderConnectorDirectoryPort {

    /**
     * Which company, type and switch a connector id from a webhook URL belongs to. Everything after - the
     * secret, the configuration - is read under RLS, bound to the company returned here.
     */
    Optional<ResolvedConnector> resolve(UUID connectorId);

    /**
     * Leases up to {@code limit} enabled connectors of a pulled {@code type} that are due, across every company,
     * with {@code FOR UPDATE SKIP LOCKED}, so two instances never poll the same source at once.
     *
     * @throws IllegalArgumentException when {@code type} is a webhook connector, which is never pulled
     */
    List<DuePoll> claimDuePolls(OrderConnectorType type, int limit, Duration lease);

    /** Which company and which kind of connector an id names. */
    record ResolvedConnector(UUID id, UUID companyId, OrderConnectorType type, boolean enabled) {
    }

    /** A leased poll: the connector and its company. */
    record DuePoll(UUID id, UUID companyId) {
    }
}
