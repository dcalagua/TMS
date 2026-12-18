package com.ebim.tms.settlement.application.port;

import com.ebim.tms.settlement.domain.CarrierPayment;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where payments recorded against carrier invoices are kept ({@code tms.carrier_payment}). Implemented in
 * {@code infrastructure} over the JPA repository; the method names are the repository's on purpose, so the
 * query each one runs is obvious from the call site.
 */
public interface CarrierPaymentStorePort {

    /** The business idempotency key ({@code uq_carrier_payment_reference}). */
    Optional<CarrierPayment> findByCompanyIdAndCarrierInvoiceIdAndPaymentReference(UUID companyId,
            UUID carrierInvoiceId, String paymentReference);

    List<CarrierPayment> findByCompanyIdAndCarrierInvoiceIdOrderByPaidOnAscCreatedAtAsc(UUID companyId,
            UUID carrierInvoiceId);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    CarrierPayment saveAndFlush(CarrierPayment entity);
}
