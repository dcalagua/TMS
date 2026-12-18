package com.ebim.tms.settlement.infrastructure;

import com.ebim.tms.settlement.application.port.CarrierInvoiceStorePort;
import com.ebim.tms.settlement.domain.CarrierInvoice;
import com.ebim.tms.settlement.domain.FreightMatcher;
import com.ebim.tms.settlement.domain.InvoiceStatus;
import com.ebim.tms.settlement.domain.tax.DocumentKind;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.persistence.SpringDataPages;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

/** {@link CarrierInvoiceStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class CarrierInvoiceStoreAdapter implements CarrierInvoiceStorePort {

    private final CarrierInvoiceRepository invoices;

    public CarrierInvoiceStoreAdapter(CarrierInvoiceRepository invoices) {
        this.invoices = invoices;
    }

    @Override
    public boolean existsByCompanyIdAndCarrierIdAndInvoiceNumber(UUID companyId, UUID carrierId,
            String invoiceNumber) {
        return invoices.existsByCompanyIdAndCarrierIdAndInvoiceNumber(companyId, carrierId, invoiceNumber);
    }

    @Override
    public boolean existsByCompanyIdAndFiscalCountryAndIssuerTaxIdAndDocumentKindAndFiscalDocumentNumber(UUID companyId,
            String fiscalCountry, String issuerTaxId, DocumentKind documentKind, String fiscalDocumentNumber) {
        return invoices.existsByCompanyIdAndFiscalCountryAndIssuerTaxIdAndDocumentKindAndFiscalDocumentNumber(companyId,
                fiscalCountry, issuerTaxId, documentKind, fiscalDocumentNumber);
    }

    @Override
    public Optional<CarrierInvoice> findByCompanyIdAndCarrierIdAndInvoiceNumber(UUID companyId, UUID carrierId,
            String invoiceNumber) {
        return invoices.findByCompanyIdAndCarrierIdAndInvoiceNumber(companyId, carrierId, invoiceNumber);
    }

    @Override
    public Optional<CarrierInvoice> findByCompanyIdAndFiscalCountryAndIssuerTaxIdAndDocumentKindAndFiscalDocumentNumber(
            UUID companyId, String fiscalCountry, String issuerTaxId, DocumentKind documentKind,
            String fiscalDocumentNumber) {
        return invoices.findByCompanyIdAndFiscalCountryAndIssuerTaxIdAndDocumentKindAndFiscalDocumentNumber(companyId,
                fiscalCountry, issuerTaxId, documentKind, fiscalDocumentNumber);
    }

    @Override
    public List<CarrierInvoice> findByCompanyIdAndIdIn(UUID companyId, Collection<UUID> ids) {
        return invoices.findByCompanyIdAndIdIn(companyId, ids);
    }

    @Override
    public List<CarrierInvoice> findByCompanyIdAndReferencedInvoiceIdOrderByCreatedAtAsc(UUID companyId,
            UUID referencedInvoiceId) {
        return invoices.findByCompanyIdAndReferencedInvoiceIdOrderByCreatedAtAsc(companyId, referencedInvoiceId);
    }

    @Override
    public Optional<CarrierInvoice> findByIdAndCompanyId(UUID id, UUID companyId) {
        return invoices.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public Optional<CarrierInvoice> findByIdAndCompanyIdAndCarrierId(UUID id, UUID companyId, UUID carrierId) {
        return invoices.findByIdAndCompanyIdAndCarrierId(id, companyId, carrierId);
    }

    @Override
    public Optional<CarrierInvoice> findByIdAndCompanyIdForUpdate(UUID id, UUID companyId) {
        return invoices.findByIdAndCompanyIdForUpdate(id, companyId);
    }

    @Override
    public CarrierInvoice save(CarrierInvoice entity) {
        return invoices.save(entity);
    }

    @Override
    public CarrierInvoice saveAndFlush(CarrierInvoice entity) {
        return invoices.saveAndFlush(entity);
    }

    @Override
    public PageResponse<CarrierInvoice> findPage(UUID companyId, UUID carrierId, Collection<InvoiceStatus> statuses,
            List<SortTerm> order, int page, int size) {
        PageRequest request = SpringDataPages.request(page, size, order);
        boolean byStatus = statuses != null && !statuses.isEmpty();
        Page<CarrierInvoice> found;
        if (carrierId != null && byStatus) {
            found = invoices.findByCompanyIdAndCarrierIdAndStatusIn(companyId, carrierId, statuses, request);
        } else if (carrierId != null) {
            found = invoices.findByCompanyIdAndCarrierId(companyId, carrierId, request);
        } else if (byStatus) {
            found = invoices.findByCompanyIdAndStatusIn(companyId, statuses, request);
        } else {
            found = invoices.findByCompanyId(companyId, request);
        }
        return SpringDataPages.response(found, page, size);
    }

    @Override
    public List<CarrierInvoice> findByCompanyIdAndCarrierIdOrderByInvoiceDateDescCreatedAtDesc(UUID companyId,
            UUID carrierId, int limit) {
        return invoices.findByCompanyIdAndCarrierIdOrderByInvoiceDateDescCreatedAtDesc(companyId, carrierId,
                PageRequest.of(0, limit));
    }

    @Override
    public Set<FreightMatcher.TripCharge> findTripChargesBilledOnOtherInvoices(UUID companyId,
            Collection<UUID> tripIds, UUID excludedInvoiceId) {
        return invoices.findTripChargesBilledOnOtherInvoices(companyId, tripIds, excludedInvoiceId);
    }

    @Override
    public List<ApprovedTripSum> sumApprovedLinesForTrip(UUID companyId, UUID tripId, String currency,
            Collection<InvoiceStatus> statuses) {
        return invoices.sumApprovedLinesForTrip(companyId, tripId, currency,
                statuses).stream() .map(row -> new ApprovedTripSum((UUID) row[0], (String) row[1],
                (BigDecimal) row[2])) .toList();
    }
}
