package com.ebim.tms.settlement.application.port;

import com.ebim.tms.settlement.domain.CarrierPaymentRequest;
import com.ebim.tms.settlement.domain.PaymentRequestStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where payment requests awaiting a second person are kept ({@code tms.carrier_payment_request}).
 * Implemented in {@code infrastructure} over the JPA repository; the method names are the repository's on
 * purpose, so the query each one runs is obvious from the call site.
 */
public interface CarrierPaymentRequestStorePort {

    long countByCompanyIdAndStatus(UUID companyId, PaymentRequestStatus status);

    boolean existsByCompanyIdAndCarrierInvoiceIdAndPaymentReferenceAndStatus(UUID companyId,
            UUID carrierInvoiceId, String paymentReference, PaymentRequestStatus status);

    List<CarrierPaymentRequest> findByCompanyIdAndCarrierInvoiceIdOrderByRequestedAtAsc(UUID companyId,
            UUID carrierInvoiceId);

    Optional<CarrierPaymentRequest> findByIdAndCompanyIdAndCarrierInvoiceId(UUID id, UUID companyId,
            UUID carrierInvoiceId);

    CarrierPaymentRequest save(CarrierPaymentRequest entity);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    CarrierPaymentRequest saveAndFlush(CarrierPaymentRequest entity);

    /** The company's oldest {@code limit} payment requests in this status. */
    List<CarrierPaymentRequest> findByCompanyIdAndStatusOrderByRequestedAtAsc(UUID companyId,
            PaymentRequestStatus status, int limit);
}
