package com.ebim.tms.settlement.infrastructure;

import com.ebim.tms.settlement.application.port.CarrierPaymentStorePort;
import com.ebim.tms.settlement.domain.CarrierPayment;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link CarrierPaymentStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class CarrierPaymentStoreAdapter implements CarrierPaymentStorePort {

    private final CarrierPaymentRepository payments;

    public CarrierPaymentStoreAdapter(CarrierPaymentRepository payments) {
        this.payments = payments;
    }

    @Override
    public Optional<CarrierPayment> findByCompanyIdAndCarrierInvoiceIdAndPaymentReference(UUID companyId,
            UUID carrierInvoiceId, String paymentReference) {
        return payments.findByCompanyIdAndCarrierInvoiceIdAndPaymentReference(companyId, carrierInvoiceId,
                paymentReference);
    }

    @Override
    public List<CarrierPayment> findByCompanyIdAndCarrierInvoiceIdOrderByPaidOnAscCreatedAtAsc(UUID companyId,
            UUID carrierInvoiceId) {
        return payments.findByCompanyIdAndCarrierInvoiceIdOrderByPaidOnAscCreatedAtAsc(companyId, carrierInvoiceId);
    }

    @Override
    public CarrierPayment saveAndFlush(CarrierPayment entity) {
        return payments.saveAndFlush(entity);
    }
}
