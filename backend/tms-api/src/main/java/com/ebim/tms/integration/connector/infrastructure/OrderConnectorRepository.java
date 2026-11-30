package com.ebim.tms.integration.connector.infrastructure;

import com.ebim.tms.integration.connector.domain.OrderConnector;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * The connectors of a company (V88). Every finder names the company; RLS (ADR-005) filters the same
 * rows again. The one cross-tenant read - which company a webhook URL belongs to - is
 * {@link OrderConnectorDirectory}, not here.
 */
public interface OrderConnectorRepository extends JpaRepository<OrderConnector, UUID> {

    List<OrderConnector> findByCompanyIdOrderByNameAsc(UUID companyId);

    Optional<OrderConnector> findByIdAndCompanyId(UUID id, UUID companyId);

    boolean existsByCompanyIdAndName(UUID companyId, String name);

    boolean existsByCompanyIdAndNameAndIdNot(UUID companyId, String name, UUID id);

    /**
     * What one Odoo poll leaves behind: the cursor it reached, when the next is due and what went
     * wrong, if anything. A statement of its own rather than an entity save, so a person editing the
     * connector at that moment does not get an optimistic-lock failure from a machine.
     */
    @Modifying
    @Query(value = """
            UPDATE tms.order_connector
               SET poll_cursor = COALESCE(:cursor, poll_cursor),
                   next_poll_at = :nextPollAt,
                   last_polled_at = :polledAt,
                   last_poll_error = :error
             WHERE id = :id AND company_id = :companyId
            """, nativeQuery = true)
    int recordPoll(@Param("id") UUID id, @Param("companyId") UUID companyId, @Param("cursor") String cursor,
            @Param("nextPollAt") OffsetDateTime nextPollAt, @Param("polledAt") OffsetDateTime polledAt,
            @Param("error") String error);

    @Modifying
    @Query(value = """
            UPDATE tms.order_connector SET last_event_at = :at
             WHERE id = :id AND company_id = :companyId
            """, nativeQuery = true)
    int touchLastEvent(@Param("id") UUID id, @Param("companyId") UUID companyId, @Param("at") OffsetDateTime at);

    /** "Poll now": the next poll is due immediately. */
    @Modifying
    @Query(value = """
            UPDATE tms.order_connector SET next_poll_at = NULL
             WHERE id = :id AND company_id = :companyId
            """, nativeQuery = true)
    int pollSoon(@Param("id") UUID id, @Param("companyId") UUID companyId);
}
