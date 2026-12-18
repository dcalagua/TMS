package com.ebim.tms.orders.application.port;

import com.ebim.tms.orders.application.OrderFilter;
import com.ebim.tms.orders.domain.OrderPriority;
import com.ebim.tms.orders.domain.OrderStatus;
import com.ebim.tms.orders.domain.TransportOrder;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.reference.PlannableOrderQuery;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Where transport orders are kept ({@code tms.transport_order}). Implemented in {@code infrastructure}
 * over the JPA repository; the method names are the repository's on purpose, so the query each one runs is
 * obvious from the call site.
 */
public interface TransportOrderStorePort {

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
    List<OrderStatusCount> countByStatusForServiceDates(UUID companyId, LocalDate from, LocalDate to);

    boolean existsByCompanyIdAndExternalSourceAndExternalReference(UUID companyId, String externalSource,
            String externalReference);

    boolean existsByCompanyIdAndExternalSourceAndExternalReferenceAndIdNot(UUID companyId,
            String externalSource, String externalReference, UUID id);

    List<TransportOrder> findAllById(Iterable<UUID> ids);

    /**
     * Resolves the order a sending system's own key names, for the inbound integration upsert.
     * The pair is unique per company ({@code uq_transport_order_external}), so at most one row
     * can match - which is what makes a redelivery an update rather than a duplicate.
     */
    Optional<TransportOrder> findByCompanyIdAndExternalSourceAndExternalReference(UUID companyId,
            String externalSource, String externalReference);

    /**  One order by its TMS number, company-scoped - the integration read of WAREHOUSE_EXECUTION_V1 7.4. */
    Optional<TransportOrder> findByCompanyIdAndOrderNumber(UUID companyId, String orderNumber);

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
    Optional<TransportOrder> findByIdAndCompanyIdForUpdate(UUID id, UUID companyId);

    /**
     * The batched sibling of {@link #findByIdAndCompanyId}, for resolving a page's worth of
     * references in one query. The company predicate is in the query rather than applied to the
     * result in Java: a row of another tenant must never be loaded at all, not merely discarded
     * after loading.
     */
    List<TransportOrder> findByIdInAndCompanyId(Collection<UUID> ids, UUID companyId);

    /**
     * Which of {@code references} this company already holds under {@code externalSource} - the
     * bulk import's idempotency check, answered in one query for the whole file rather than one
     * {@code exists} per order.
     *
     * <p>Returns only the reference strings: the import needs to know <em>whether</em> an order
     * exists, never anything about it, and loading a page's worth of entities to answer a
     * membership question would be a needless read of data the caller must not act on.
     */
    List<String> findExistingExternalReferences(UUID companyId, String externalSource,
            Collection<String> references);

    /**
     * Those of {@code ids} in {@code companyId} with a measured line, lines fetched in the same
     * statement - what planning re-stacks for a vehicle (ADR-022 section 5,
     * {@code OrderPlanningPort.geometryProfilesOf}). {@code max_stack_height_m} is set exactly when a
     * line was measured, so the predicate keeps every other order out of the fetch.
     */
    List<TransportOrder> findWithMeasuredLines(Collection<UUID> ids, UUID companyId);

    void flush();

    /**
     * The next value of {@code tms.transport_order_number_seq} - {@code OrderService} formats
     * it into {@code order_number}. A plain {@code nextval()} call, not an entity read, so it
     * never participates in optimistic locking or the persistence context.
     */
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
    List<Long> nextOrderNumberValues(int count);

    List<TransportOrder> saveAll(Iterable<TransportOrder> entities);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    TransportOrder saveAndFlush(TransportOrder entity);

    /**
     * Orders per lifecycle state - a Spring Data projection, declared here so the application reads the rows
     * without knowing the repository.
     */
    interface OrderStatusCount {
        OrderStatus getStatus();

        long getOrderCount();
    }

    /**
     * What the Scheduling and Release board narrows by in SQL (ADR-014): the stored filters. {@code hasHold}
     * null means either; {@code rescheduledOnly} keeps the orders rescheduled at least once (V95).
     */
    record BoardCriteria(String orderNumber, UUID originId, LocalDate serviceDateFrom, LocalDate serviceDateTo,
            Collection<OrderStatus> statuses, OrderPriority priority, String customer, Boolean hasHold,
            boolean rescheduledOnly) {
    }

    /** Locks {@code ids} in id order and refreshes those this transaction already loaded (see the repository). */
    void lockAndRefresh(Collection<UUID> ids, UUID companyId);

    /** At most {@code limit} orders a tracking widget lookup may mean (V86), newest first. */
    List<TransportOrder> findWidgetCandidates(UUID companyId, String orderNumber, String reference, int limit);

    /**
     * The order feed (V61): the company's orders in one of {@code statuses}, touched at or after
     * {@code updatedSince} when it is given, oldest-touched first with the id as tie-breaker.
     */
    PageResponse<TransportOrder> findPublishable(UUID companyId, Collection<OrderStatus> statuses,
            OffsetDateTime updatedSince, int page, int size);

    /** One page of the company's orders that match the filter, in the order given. */
    PageResponse<TransportOrder> findPage(UUID companyId, OrderFilter filter, List<SortTerm> order, int page,
            int size);

    /**
     * How many of the company's orders that match the filter are in each status - every status, zero when
     * nothing matches. The filter's own status is not applied: these are the counts of the status tabs.
     */
    Map<OrderStatus, Long> countByStatus(UUID companyId, OrderFilter filter);

    /**
     * One page of planning candidates (ADR-014 section 7): {@code READY_FOR_PLANNING} orders of the query's
     * service date *and* with no active blocking hold - in the same statement, so the count and the page agree.
     */
    PageResponse<TransportOrder> findPlanningCandidates(PlannableOrderQuery query, List<SortTerm> order, int page,
            int size);

    /** One page of the board's orders, in the order given. */
    PageResponse<TransportOrder> findBoardPage(UUID companyId, BoardCriteria criteria, List<SortTerm> order,
            int page, int size);

    /** How many orders the board's stored filters match. */
    long countBoard(UUID companyId, BoardCriteria criteria);

    /** Every order the board's stored filters match, in the order given - the caller bounds the count first. */
    List<TransportOrder> findBoard(UUID companyId, BoardCriteria criteria, List<SortTerm> order);
}
