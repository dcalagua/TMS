package com.ebim.tms.settlement.application.port;

import com.ebim.tms.settlement.domain.CarrierInvoice;
import com.ebim.tms.settlement.domain.FreightMatcher;
import com.ebim.tms.settlement.domain.InvoiceStatus;
import com.ebim.tms.settlement.domain.tax.DocumentKind;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Where carriers' invoices and notes are kept ({@code tms.carrier_invoice}). Implemented in {@code
 * infrastructure} over the JPA repository; the method names are the repository's on purpose, so the query
 * each one runs is obvious from the call site.
 */
public interface CarrierInvoiceStorePort {

    boolean existsByCompanyIdAndCarrierIdAndInvoiceNumber(UUID companyId, UUID carrierId, String invoiceNumber);

    /**
     * Whether this issuer already sent this fiscal document (V66, backed by
     * {@code uq_carrier_invoice_fiscal_document}).
     */
    boolean existsByCompanyIdAndFiscalCountryAndIssuerTaxIdAndDocumentKindAndFiscalDocumentNumber(UUID companyId,
            String fiscalCountry, String issuerTaxId, DocumentKind documentKind, String fiscalDocumentNumber);

    /** A document without a fiscal identity, by its carrier and printed number (V67). */
    Optional<CarrierInvoice> findByCompanyIdAndCarrierIdAndInvoiceNumber(UUID companyId, UUID carrierId,
            String invoiceNumber);

    /** A fiscal document as the ERP names it (V67, the payment's invoice key). */
    Optional<CarrierInvoice> findByCompanyIdAndFiscalCountryAndIssuerTaxIdAndDocumentKindAndFiscalDocumentNumber(
            UUID companyId, String fiscalCountry, String issuerTaxId, DocumentKind documentKind,
            String fiscalDocumentNumber);

    /** Invoices by id within a company: the journal names the invoice a consumption came from (V65). */
    List<CarrierInvoice> findByCompanyIdAndIdIn(UUID companyId, Collection<UUID> ids);

    /** The credit and debit notes that correct one invoice (V66). */
    List<CarrierInvoice> findByCompanyIdAndReferencedInvoiceIdOrderByCreatedAtAsc(UUID companyId,
            UUID referencedInvoiceId);

    Optional<CarrierInvoice> findByIdAndCompanyId(UUID id, UUID companyId);

    Optional<CarrierInvoice> findByIdAndCompanyIdAndCarrierId(UUID id, UUID companyId, UUID carrierId);

    /**
     * The invoice under a write lock, for the decisions that must happen once.
     *
     * <p>Approval and export both read the invoice, check its state and write a row that must not
     * exist twice. The {@code @Version} column catches the stale write; this lock stops the two
     * transactions interleaving in the first place, so the loser fails on a state check with a
     * sentence rather than on an optimistic-lock exception nobody can act on.
     */
    Optional<CarrierInvoice> findByIdAndCompanyIdForUpdate(UUID id, UUID companyId);

    CarrierInvoice save(CarrierInvoice entity);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    CarrierInvoice saveAndFlush(CarrierInvoice entity);

    /** What approved invoices billed for one trip: the invoice and the sum of that trip's lines on it. */
    record ApprovedTripSum(UUID invoiceId, String invoiceNumber, BigDecimal amount) {
    }

    /**
     * One page of the company's documents, of one carrier and in some statuses when given, in the order given.
     */
    PageResponse<CarrierInvoice> findPage(UUID companyId, UUID carrierId, Collection<InvoiceStatus> statuses,
            List<SortTerm> order, int page, int size);

    /**
     * The carrier portal's list (V67): one carrier's newest {@code limit} documents. The carrier predicate is
     * also {@code p_carrier_scope} in the database; this filter is the one Java owes on its own.
     */
    List<CarrierInvoice> findByCompanyIdAndCarrierIdOrderByInvoiceDateDescCreatedAtDesc(UUID companyId,
            UUID carrierId, int limit);

    /**
     * Which (shipment, charge) pairs of these shipments some <b>other</b> live invoice of this company already
     * bills (V64). A null charge code (every V46 line) reads as {@code FREIGHT}.
     */
    Set<FreightMatcher.TripCharge> findTripChargesBilledOnOtherInvoices(UUID companyId, Collection<UUID> tripIds,
            UUID excludedInvoiceId);

    /**
     * What already-approved invoices (never notes) of one currency billed for one trip, per invoice. Read when
     * an accrual is born after its invoice was approved (V65), so the order the two happened in does not
     * change the balance.
     */
    List<ApprovedTripSum> sumApprovedLinesForTrip(UUID companyId, UUID tripId, String currency,
            Collection<InvoiceStatus> statuses);
}
