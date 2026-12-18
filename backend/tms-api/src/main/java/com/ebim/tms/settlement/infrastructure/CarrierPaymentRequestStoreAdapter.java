package com.ebim.tms.settlement.infrastructure;

import com.ebim.tms.settlement.application.port.CarrierPaymentRequestStorePort;
import com.ebim.tms.settlement.domain.CarrierPaymentRequest;
import com.ebim.tms.settlement.domain.PaymentRequestStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

/** {@link CarrierPaymentRequestStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class CarrierPaymentRequestStoreAdapter implements CarrierPaymentRequestStorePort {

    private final CarrierPaymentRequestRepository requests;

    public CarrierPaymentRequestStoreAdapter(CarrierPaymentRequestRepository requests) {
        this.requests = requests;
    }

    @Override
    public long countByCompanyIdAndStatus(UUID companyId, PaymentRequestStatus status) {
        return requests.countByCompanyIdAndStatus(companyId, status);
    }

    @Override
    public boolean existsByCompanyIdAndCarrierInvoiceIdAndPaymentReferenceAndStatus(UUID companyId,
            UUID carrierInvoiceId, String paymentReference, PaymentRequestStatus status) {
        return requests.existsByCompanyIdAndCarrierInvoiceIdAndPaymentReferenceAndStatus(companyId, carrierInvoiceId,
                paymentReference, status);
    }

    @Override
    public List<CarrierPaymentRequest> findByCompanyIdAndCarrierInvoiceIdOrderByRequestedAtAsc(UUID companyId,
            UUID carrierInvoiceId) {
        return requests.findByCompanyIdAndCarrierInvoiceIdOrderByRequestedAtAsc(companyId, carrierInvoiceId);
    }

    @Override
    public Optional<CarrierPaymentRequest> findByIdAndCompanyIdAndCarrierInvoiceId(UUID id, UUID companyId,
            UUID carrierInvoiceId) {
        return requests.findByIdAndCompanyIdAndCarrierInvoiceId(id, companyId, carrierInvoiceId);
    }

    @Override
    public CarrierPaymentRequest save(CarrierPaymentRequest entity) {
        return requests.save(entity);
    }

    @Override
    public CarrierPaymentRequest saveAndFlush(CarrierPaymentRequest entity) {
        return requests.saveAndFlush(entity);
    }

    @Override
    public List<CarrierPaymentRequest> findByCompanyIdAndStatusOrderByRequestedAtAsc(UUID companyId,
            PaymentRequestStatus status, int limit) {
        return requests.findByCompanyIdAndStatusOrderByRequestedAtAsc(companyId, status, PageRequest.of(0, limit));
    }
}
