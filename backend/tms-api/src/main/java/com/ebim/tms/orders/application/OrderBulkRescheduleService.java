package com.ebim.tms.orders.application;

import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.shared.security.CompanyScope;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

/**
 * Bulk «Reprogramar» (V95, ADR-043): the single-order rule, called once per order.
 *
 * <p><b>Deliberately not {@code @Transactional}</b>, exactly like {@link OrderReleaseService}: each order is
 * its own transaction through {@link OrderRescheduleService#rescheduleOne}, so one refused order never rolls
 * back the ones rescheduled beside it - or the trip another one came off - and a 207 means precisely "these
 * were rescheduled, these were not, and here is why".
 */
@Service
public class OrderBulkRescheduleService {

    private final OrderRescheduleService rescheduleService;

    public OrderBulkRescheduleService(OrderRescheduleService rescheduleService) {
        this.rescheduleService = rescheduleService;
    }

    /** One result per order. */
    @DeclaredNullability
    public record BulkRescheduleResult(int submitted, int rescheduled, int refused, List<Item> results) {

        public BulkRescheduleResult {
            results = List.copyOf(results);
        }

        static BulkRescheduleResult of(List<Item> results) {
            int refused = (int) results.stream().filter(item -> !item.rescheduled()).count();
            return new BulkRescheduleResult(results.size(), results.size() - refused, refused, results);
        }

        public boolean anyRefused() {
            return refused > 0;
        }

        /** What became of one order of the batch. */
        public enum Outcome {
            RESCHEDULED,
            REFUSED
        }

        /**
         * @param releasedFromShipment the trip(s) the order came off, null when none
         * @param message why it was refused, null when it was not
         */
        @DeclaredNullability
        public record Item(int index, UUID orderId, @Nullable String orderNumber, boolean rescheduled, Outcome outcome,
                @Nullable LocalDate fromServiceDate, @Nullable LocalDate serviceDate,
                @Nullable String releasedFromShipment, @Nullable String message) {
        }
    }

    public BulkRescheduleResult rescheduleAll(CompanyScope scope, RescheduleRequests.BulkRescheduleRequest request) {
        RescheduleRequests.RescheduleRequest single = request.single();
        // The shared fields are judged once, so a bad reason is a 400 for the batch, not 200 refusals.
        RescheduleRequests.reason(single.reasonCode(), single.note());
        RescheduleRequests.requireNotPast(single.serviceDate(), scope.today());

        List<BulkRescheduleResult.Item> items = new ArrayList<>(request.orderIds().size());
        for (int index = 0; index < request.orderIds().size(); index++) {
            UUID orderId = request.orderIds().get(index);
            try {
                OrderRescheduleService.Outcome outcome = rescheduleService.rescheduleOne(scope, orderId, single);
                items.add(new BulkRescheduleResult.Item(index, orderId, outcome.order().orderNumber(), true,
                        BulkRescheduleResult.Outcome.RESCHEDULED, outcome.fromServiceDate(),
                        outcome.order().serviceDate(), outcome.release().shipmentNumbers(), null));
            } catch (ConflictException | ResourceNotFoundException | InvalidRequestException
                    | AccessDeniedException refused) {
                items.add(new BulkRescheduleResult.Item(index, orderId, null, false,
                        BulkRescheduleResult.Outcome.REFUSED, null, null, null,
                        refused.getMessage()));
            }
        }
        return BulkRescheduleResult.of(items);
    }
}
