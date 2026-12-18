package com.ebim.tms.orders.application.port;

import com.ebim.tms.shared.reference.CashPaymentMethod;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where an order's cash-on-delivery terms are kept ({@code tms.order_cash_on_delivery}, ADR-041). Implemented in
 * {@code infrastructure} over JDBC.
 */
public interface OrderCashOnDeliveryStorePort {

    /** One order's terms as stored. */
    record Row(UUID id, UUID orderId, String currency, BigDecimal amount, List<CashPaymentMethod> acceptedMethods,
            String source, String notes, long version, OffsetDateTime updatedAt, UUID updatedBy) {
    }

    Optional<Row> find(UUID companyId, UUID orderId);

    /** Insert or replace the order's terms; the version moves on every replacement. */
    Row upsert(UUID companyId, UUID orderId, String currency, BigDecimal amount,
            List<CashPaymentMethod> methods, String source, String notes, UUID actor);

    /** @return whether there was something to remove */
    boolean delete(UUID companyId, UUID orderId);
}
