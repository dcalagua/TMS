package com.ebim.tms.shared.reference;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What was collected for an order on a trip (V93, ADR-041), asked by {@code notification} when it
 * composes the «Entregado» message - so the customer may be told what they paid - and answered by
 * {@code planning}, which owns {@code tms.cod_collection}.
 */
public interface CashCollectionLookupPort {

    /**
     * The net of the collections and corrections recorded for the order on that trip (any trip when
     * {@code tripId} is null), or empty when nothing was collected.
     *
     * @return {@code paid} is money (every method but CREDIT), {@code onCredit} what was left on the
     *     customer's account; methods are the codes used, most used first
     */
    Optional<CollectedAmount> collectedFor(UUID orderId, UUID tripId, UUID companyId);

    record CollectedAmount(String currency, BigDecimal paid, BigDecimal onCredit, List<CashPaymentMethod> methods) {

        public CollectedAmount {
            methods = List.copyOf(methods);
        }
    }
}
