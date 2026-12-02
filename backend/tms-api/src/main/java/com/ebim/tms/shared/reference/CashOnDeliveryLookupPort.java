package com.ebim.tms.shared.reference;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What an order asks to be collected on delivery (V93, ADR-041), asked by {@code planning} - the
 * portal, the collection rules and the «Cobranza en ruta» report - and answered by {@code orders},
 * which owns {@code tms.order_cash_on_delivery}. Batched and company-scoped: an order of another
 * company, or one with nothing to collect, is simply absent.
 */
public interface CashOnDeliveryLookupPort {

    Map<UUID, CashOnDeliveryTerms> termsOf(Collection<UUID> orderIds, UUID companyId);

    /**
     * The order's terms, read with a row lock ({@code SELECT ... FOR UPDATE}) held to the end of the caller's
     * transaction (V98, ADR-046, defect E13): two collections of the same order - on one trip or two, by one
     * carrier or two - serialise here, so the ceiling is checked against what the other one recorded. A
     * carrier session may lock the terms of an order on its own trip (V93 policy) and nothing else.
     * Default: an unlocked read, for test doubles written as a lambda.
     */
    default java.util.Optional<CashOnDeliveryTerms> lockTerms(UUID orderId, UUID companyId) {
        return java.util.Optional.ofNullable(termsOf(java.util.Set.of(orderId), companyId).get(orderId));
    }

    /** @param acceptedMethods in the order the order lists them, never empty */
    record CashOnDeliveryTerms(UUID orderId, String currency, BigDecimal amount,
            List<CashPaymentMethod> acceptedMethods) {

        public CashOnDeliveryTerms {
            acceptedMethods = List.copyOf(acceptedMethods);
        }

        public boolean accepts(CashPaymentMethod method) {
            return acceptedMethods.contains(method);
        }
    }
}
