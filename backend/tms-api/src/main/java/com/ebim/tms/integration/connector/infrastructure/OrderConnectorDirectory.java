package com.ebim.tms.integration.connector.infrastructure;

import com.ebim.tms.integration.connector.domain.OrderConnectorType;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The two cross-tenant statements of the order connectors (ADR-038), and nothing else - the
 * counterpart of {@code TrackingTokenDirectory} and of the webhook dispatcher's claim.
 *
 * <ol>
 *   <li>{@link #resolve}: a webhook from a shop arrives with no session and no bearer credential; the
 *       connector id in its URL is how TMS learns which company it is for. One equality on a primary
 *       key returning the company, the type and the enabled flag - the secret, the configuration and
 *       everything after are read under RLS, as {@code tms_app} bound to the company returned here.</li>
 *   <li>{@link #claimDuePolls}: the Odoo poller runs on a scheduler thread with no tenant and must find
 *       the connectors that are due across every company. One {@code UPDATE ... FOR UPDATE SKIP LOCKED}
 *       that leases them (moves {@code next_poll_at} past the lease) and returns their ids, so two
 *       instances never poll the same Odoo at once. Each poll then runs bound to its company.</li>
 * </ol>
 *
 * <p>Both run on the owner connection precisely because there is no company yet; neither returns a
 * column that is not needed to find one.
 */
@Repository
public class OrderConnectorDirectory {

    /** Which company and which kind of connector an id names. */
    public record ResolvedConnector(UUID id, UUID companyId, OrderConnectorType type, boolean enabled) {
    }

    /** A leased poll: the connector and its company. */
    public record DuePoll(UUID id, UUID companyId) {
    }

    private final JdbcClient jdbc;

    public OrderConnectorDirectory(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<ResolvedConnector> resolve(UUID connectorId) {
        return jdbc.sql("SELECT id, company_id, connector_type, enabled FROM tms.order_connector WHERE id = :id")
                .param("id", connectorId)
                .query((rs, n) -> new ResolvedConnector(rs.getObject("id", UUID.class),
                        rs.getObject("company_id", UUID.class),
                        OrderConnectorType.valueOf(rs.getString("connector_type")),
                        rs.getBoolean("enabled")))
                .optional();
    }

    /**
     * Leases up to {@code limit} enabled pulled connectors of {@code type} (Odoo, SAP Business One) whose
     * poll is due. The lease is the new {@code next_poll_at}: a poll that finishes writes the real next time
     * over it, and one that dies mid-way is simply due again when the lease runs out.
     */
    public List<DuePoll> claimDuePolls(OrderConnectorType type, int limit, Duration lease) {
        if (type.isWebhook()) {
            throw new IllegalArgumentException(type + " is not pulled");
        }
        return jdbc.sql("""
                        UPDATE tms.order_connector c
                           SET next_poll_at = now() + make_interval(secs => :leaseSeconds)
                         WHERE c.id IN (SELECT id FROM tms.order_connector
                                         WHERE connector_type = :type AND enabled
                                           AND (next_poll_at IS NULL OR next_poll_at <= now())
                                         ORDER BY next_poll_at NULLS FIRST
                                         LIMIT :limit
                                         FOR UPDATE SKIP LOCKED)
                        RETURNING c.id, c.company_id
                        """)
                .param("type", type.name())
                .param("leaseSeconds", (double) lease.toSeconds())
                .param("limit", limit)
                .query((rs, n) -> new DuePoll(rs.getObject("id", UUID.class), rs.getObject("company_id", UUID.class)))
                .list();
    }
}
