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
