package com.ebim.tms.planning.application.port;

import com.ebim.tms.planning.domain.DeliveryResult;
import com.ebim.tms.planning.domain.OrderDelivery;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where orders' delivery results are kept ({@code tms.order_delivery}). Implemented in {@code
 * infrastructure} over the JPA repository; the method names are the repository's on purpose, so the query
 * each one runs is obvious from the call site.
 */
public interface OrderDeliveryStorePort {

    /**
     * What was delivered on each operating day of a range, grouped by outcome - one statement
     * behind both the report's delivery-success figure and the daily series.
     *
     * <p>Dated by the <em>trip's</em> planning date and not by {@code deliveredAt}, for the reason
     * {@code TripExceptionRepository} gives about exceptions: a handover recorded at 00:20 on a
     * shipment that left the previous evening belongs to that shipment's day. Ranging on
     * {@code deliveredAt} would move it into the next day exactly when a night shift is reading the
     * report, and would silently drop {@code NOT_ATTEMPTED}, which has no delivery time at all.
     *
     * <p>Joined to {@code Trip} through an entity join on the plain id column - {@code OrderDelivery}
     * holds no association to its trip, deliberately (it is not part of that aggregate) - which is
     * the shape {@code TripOrderAssignmentRepository.countByPlanningRunIds} already uses.
     */
    List<DeliveryDailyCount> countDailyByResultForRange(UUID companyId, LocalDate from, LocalDate to);

    /**
     * The deliveries recorded for a set of orders, for the outbound shipment payload: one query for
     * a whole shipment's order list rather than one per order.
     *
     * <p>An order can in principle appear twice - assigned to a trip, taken off it, and delivered
     * on another - so the caller reduces the result rather than assuming one row per order. In
     * practice there is one.
     */
    List<OrderDelivery> findByCompanyIdAndOrderIdIn(UUID companyId, Collection<UUID> orderIds);

    /** One trip's deliveries - the single query behind a trip detail. */
    List<OrderDelivery> findByCompanyIdAndTripId(UUID companyId, UUID tripId);

    /**
     * The row a recording replaces, if there is one. Keyed on the stop and the order rather than on
     * the id, because that pair is the delivery's real identity - {@code uq_order_delivery_stop_order}
     * says so - and the caller addressing it by URL knows nothing else.
     */
    Optional<OrderDelivery> findByCompanyIdAndTripStopIdAndOrderId(UUID companyId, UUID tripStopId,
            UUID orderId);

    Optional<OrderDelivery> findByIdAndCompanyId(UUID id, UUID companyId);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    OrderDelivery saveAndFlush(OrderDelivery entity);

    // Spring Data projections: declared here so the application reads the rows without knowing the
    // repository; the repository returns them.

    interface DeliveryDailyCount {
        LocalDate getPlanningDate();

        DeliveryResult getResult();

        long getDeliveryCount();
    }
}
