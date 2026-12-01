package com.ebim.tms.orders.infrastructure;

import com.ebim.tms.orders.domain.OrderStatus;
import com.ebim.tms.orders.domain.TransportOrder;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Company-scoped persistence for {@link TransportOrder}. See {@code LocationRepository} for the
 * isolation rule every finder here follows.
 */
public interface TransportOrderRepository
        extends JpaRepository<TransportOrder, UUID>, JpaSpecificationExecutor<TransportOrder>, TransportOrderLocking {

    Optional<TransportOrder> findByIdAndCompanyId(UUID id, UUID companyId);

    /**
     * The same row, taken under a write lock, for the execution transitions.
     *
     * <p>Dispatching a trip moves every order it carries in one transaction, and closing it out
     * does the same. Two dispatchers racing the same shipment would otherwise both read
     * {@code PLANNED} and both write, and the loser's optimistic-lock failure would abort a
     * departure that had already half happened. Taking the row lock first turns that race into a
     * short wait. Assignment does not need this - the partial unique index on
     * {@code trip_order_assignment} is what serialises it.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from TransportOrder o where o.id = :id and o.companyId = :companyId")
    Optional<TransportOrder> findByIdAndCompanyIdForUpdate(@Param("id") UUID id, @Param("companyId") UUID companyId);

    /**
     * The batched sibling of {@link #findByIdAndCompanyId}, for resolving a page's worth of
     * references in one query. The company predicate is in the query rather than applied to the
     * result in Java: a row of another tenant must never be loaded at all, not merely discarded
     * after loading.
     */
    List<TransportOrder> findByIdInAndCompanyId(Collection<UUID> ids, UUID companyId);

    /**
     * Those of {@code ids} in {@code companyId} with a measured line, lines fetched in the same
     * statement - what planning re-stacks for a vehicle (ADR-022 section 5,
     * {@code OrderPlanningPort.geometryProfilesOf}). {@code max_stack_height_m} is set exactly when a
     * line was measured, so the predicate keeps every other order out of the fetch.
     */
    @Query("SELECT DISTINCT o FROM TransportOrder o LEFT JOIN FETCH o.lines "
            + "WHERE o.id IN :ids AND o.companyId = :companyId AND o.maxStackHeightM IS NOT NULL")
    List<TransportOrder> findWithMeasuredLines(@Param("ids") Collection<UUID> ids,
            @Param("companyId") UUID companyId);

    /** Candidates for an exact (external_source, external_reference) match, company-scoped. */
    List<TransportOrder> findByCompanyIdAndExternalReferenceIn(UUID companyId, Collection<String> externalReferences);

    boolean existsByCompanyIdAndExternalSourceAndExternalReference(UUID companyId, String externalSource, String externalReference);

    /**
     * The orders a tracking widget lookup may mean (V86): the one with this TMS number, or those with this
     * external reference - each predicate on an index (V10's unique order number, V86's partial
     * {@code (company_id, external_reference)}). Newest first; the caller bounds the page.
     */
    @Query("""
            select o from TransportOrder o
             where o.companyId = :companyId
               and (o.orderNumber = :orderNumber or o.externalReference = :reference)
             order by o.createdAt desc
            """)
    List<TransportOrder> findWidgetCandidates(@Param("companyId") UUID companyId,
            @Param("orderNumber") String orderNumber, @Param("reference") String reference, Pageable page);

    /** One order by its TMS number, company-scoped - the integration read of WAREHOUSE_EXECUTION_V1 7.4. */
    Optional<TransportOrder> findByCompanyIdAndOrderNumber(UUID companyId, String orderNumber);

    /**
     * The order feed (V61): this company's orders in one of {@code statuses}, touched at or after
     * {@code updatedSince}, oldest-touched first with the id as tie-breaker - the shape
     * of {@code TripRepository.findPublishable}, served by {@code ix_transport_order_company_status_updated}.
     */
    @Query("SELECT o FROM TransportOrder o WHERE o.companyId = :companyId AND o.status IN :statuses "
            + "AND o.updatedAt >= :updatedSince ORDER BY o.updatedAt ASC, o.id ASC")
    Page<TransportOrder> findPublishable(@Param("companyId") UUID companyId,
            @Param("statuses") Collection<OrderStatus> statuses,
            @Param("updatedSince") OffsetDateTime updatedSince, Pageable pageable);

    /**
     * {@link #findPublishable} without a lower bound. Two queries rather than {@code :since IS NULL OR}:
     * PostgreSQL cannot type a null bind parameter that appears only in an {@code IS NULL} test.
     */
    @Query("SELECT o FROM TransportOrder o WHERE o.companyId = :companyId AND o.status IN :statuses "
            + "ORDER BY o.updatedAt ASC, o.id ASC")
    Page<TransportOrder> findPublishable(@Param("companyId") UUID companyId,
            @Param("statuses") Collection<OrderStatus> statuses, Pageable pageable);

    /**
     * Resolves the order a sending system's own key names, for the inbound integration upsert.
     * The pair is unique per company ({@code uq_transport_order_external}), so at most one row
     * can match - which is what makes a redelivery an update rather than a duplicate.
     */
    Optional<TransportOrder> findByCompanyIdAndExternalSourceAndExternalReference(
            UUID companyId, String externalSource, String externalReference);

    /**
     * Which of {@code references} this company already holds under {@code externalSource} - the
     * bulk import's idempotency check, answered in one query for the whole file rather than one
     * {@code exists} per order.
     *
     * <p>Returns only the reference strings: the import needs to know <em>whether</em> an order
     * exists, never anything about it, and loading a page's worth of entities to answer a
     * membership question would be a needless read of data the caller must not act on.
     */
    @Query("""
            SELECT o.externalReference FROM TransportOrder o
             WHERE o.companyId = :companyId
               AND o.externalSource = :externalSource
               AND o.externalReference IN :references
            """)
    List<String> findExistingExternalReferences(UUID companyId, String externalSource, Collection<String> references);

    boolean existsByCompanyIdAndExternalSourceAndExternalReferenceAndIdNot(
            UUID companyId, String externalSource, String externalReference, UUID id);

    /**
     * The next value of {@code tms.transport_order_number_seq} - {@code OrderService} formats
     * it into {@code order_number}. A plain {@code nextval()} call, not an entity read, so it
     * never participates in optimistic locking or the persistence context.
     */
    @Query(value = "SELECT nextval('tms.transport_order_number_seq')", nativeQuery = true)
    long nextOrderNumberValue();

    /**
     * {@code count} sequence values in one round trip, for the bulk import. Calling
     * {@link #nextOrderNumberValue()} once per order would make a 1,000-order file 1,000
     * round trips before a single row is written, which is the difference between an import
     * that feels instant and one an operator watches a spinner through.
     *
     * <p>The values are still allocated one at a time by the sequence, so they carry the same
     * no-gap-reuse and no-collision guarantee a single {@code nextval} does; only the network
     * cost is amortised.
     */
    @Query(value = "SELECT nextval('tms.transport_order_number_seq') FROM generate_series(1, :count)",
            nativeQuery = true)
    List<Long> nextOrderNumberValues(int count);

    /**
     * How many orders this company owes each service day in a range, grouped by lifecycle state -
     * the whole of {@code OrderPlanningPort.backlogTotals} in one statement.
     *
     * <p>Counted rather than fetched, for the reason every other aggregate in this codebase is: the
     * KPI report is about a quarter of a company that plans 10,000 orders a day, and a screen that
     * downloaded them to count them would move a million rows to render one card.
     *
     * <p>States with no order are simply absent from the result, so the caller defaults them to
     * zero rather than the query padding four rows it did not find - the same contract
     * {@code TripRepository.countByStatusForDay} documents.
     */
    @Query("""
            SELECT o.status AS status, COUNT(o) AS orderCount
              FROM TransportOrder o
             WHERE o.companyId = :companyId
               AND o.serviceDate BETWEEN :from AND :to
             GROUP BY o.status
            """)
    List<OrderStatusCount> countByStatusForServiceDates(
            UUID companyId, LocalDate from, LocalDate to);

    interface OrderStatusCount {
        OrderStatus getStatus();

        long getOrderCount();
    }
}
