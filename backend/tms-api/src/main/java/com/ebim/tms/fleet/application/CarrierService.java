package com.ebim.tms.fleet.application;

import com.ebim.tms.fleet.application.port.CarrierStorePort;
import com.ebim.tms.fleet.domain.Carrier;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.PageQuery;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditAction;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.audit.AuditAggregateType;
import com.ebim.tms.shared.audit.AuditRecorder;
import com.ebim.tms.shared.security.CompanyScope;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Carrier use cases. Takes a {@link CompanyScope}, never a company id - see
 * {@code com.ebim.tms.masterdata.application.LocationService} for the contract this follows.
 */
@Service
public class CarrierService {

    private static final Set<String> SORTABLE_PROPERTIES =
            Set.of("code", "businessName", "active", "createdAt", "updatedAt");
    private static final Pattern EMAIL_SHAPE = Pattern.compile("^[^@\\s]+@[^@\\s]+[.][^@\\s]+$");

    private final CarrierStorePort carrierStore;
    private final AuditActorProvider auditActorProvider;
    private final AuditRecorder auditRecorder;

    public CarrierService(CarrierStorePort carrierStore, AuditActorProvider auditActorProvider,
            AuditRecorder auditRecorder) {
        this.carrierStore = carrierStore;
        this.auditActorProvider = auditActorProvider;
        this.auditRecorder = auditRecorder;
    }

    @Transactional(readOnly = true)
    public PageResponse<CarrierView> list(CompanyScope scope, CarrierFilter filter, PageQuery pageQuery) {
        PageResponse<Carrier> page = carrierStore.findPage(scope.companyId(), filter, order(pageQuery),
                pageQuery.pageNumber(), pageQuery.pageSize());
        List<CarrierView> content = page.content().stream().map(CarrierView::from).toList();
        return new PageResponse<>(content, pageQuery.pageNumber(), pageQuery.pageSize(), page.totalElements());
    }

    @Transactional(readOnly = true)
    public CarrierView get(CompanyScope scope, UUID id) {
        return CarrierView.from(find(scope, id));
    }

    @Transactional
    public CarrierView create(CompanyScope scope, CarrierRequest request) {
        String code = normalize(request.code());
        String taxIdType = normalize(request.taxIdType());
        String taxIdValue = normalize(request.taxIdValue());
        String email = normalizeEmail(request.email());
        validateEmail(email);
        if (carrierStore.existsByCompanyIdAndCode(scope.companyId(), code)) {
            throw duplicateCode(code);
        }
        if (carrierStore.existsByCompanyIdAndTaxIdTypeAndTaxIdValue(scope.companyId(), taxIdType, taxIdValue)) {
            throw duplicateTaxId(taxIdType, taxIdValue);
        }

        UUID actorId = auditActorProvider.requireAppUserId();
        Carrier carrier = new Carrier(scope.companyId(), code, request.businessName().trim(), taxIdType, taxIdValue,
                blankToNull(request.contactName()), blankToNull(request.phone()), email,
                blankToNull(request.externalReference()), actorId);
        carrier.changePaymentTerms(request.paymentTermsDays());
        Carrier saved = saveOrConflict(carrier, code);
        auditRecorder.record(scope, AuditAggregateType.CARRIER, saved.id(), AuditAction.CREATE,
                Map.of("code", saved.code()));
        return CarrierView.from(saved);
    }

    @Transactional
    public CarrierView update(CompanyScope scope, UUID id, CarrierRequest request) {
        Carrier carrier = find(scope, id);
        String code = normalize(request.code());
        String taxIdType = normalize(request.taxIdType());
        String taxIdValue = normalize(request.taxIdValue());
        String email = normalizeEmail(request.email());
        validateEmail(email);
        if (carrierStore.existsByCompanyIdAndCodeAndIdNot(scope.companyId(), code, id)) {
            throw duplicateCode(code);
        }
        if (carrierStore.existsByCompanyIdAndTaxIdTypeAndTaxIdValueAndIdNot(
                scope.companyId(), taxIdType, taxIdValue, id)) {
            throw duplicateTaxId(taxIdType, taxIdValue);
        }

        UUID actorId = auditActorProvider.requireAppUserId();
        carrier.applyChanges(code, request.businessName().trim(), taxIdType, taxIdValue,
                blankToNull(request.contactName()), blankToNull(request.phone()), email,
                blankToNull(request.externalReference()), actorId);
        carrier.changePaymentTerms(request.paymentTermsDays());
        Carrier saved = saveOrConflict(carrier, code);
        auditRecorder.record(scope, AuditAggregateType.CARRIER, saved.id(), AuditAction.UPDATE,
                Map.of("code", saved.code()));
        return CarrierView.from(saved);
    }

    @Transactional
    public CarrierView activate(CompanyScope scope, UUID id) {
        Carrier carrier = find(scope, id);
        carrier.activate(auditActorProvider.requireAppUserId());
        Carrier saved = carrierStore.save(carrier);
        auditRecorder.record(scope, AuditAggregateType.CARRIER, saved.id(), AuditAction.ACTIVATE,
                Map.of("code", saved.code()));
        return CarrierView.from(saved);
    }

    @Transactional
    public CarrierView deactivate(CompanyScope scope, UUID id) {
        Carrier carrier = find(scope, id);
        carrier.deactivate(auditActorProvider.requireAppUserId());
        Carrier saved = carrierStore.save(carrier);
        auditRecorder.record(scope, AuditAggregateType.CARRIER, saved.id(), AuditAction.DEACTIVATE,
                Map.of("code", saved.code()));
        return CarrierView.from(saved);
    }

    Carrier find(CompanyScope scope, UUID id) {
        return carrierStore.findByIdAndCompanyId(id, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Carrier not found."));
    }

    private Carrier saveOrConflict(Carrier carrier, String code) {
        try {
            return carrierStore.saveAndFlush(carrier);
        } catch (DataIntegrityViolationException raced) {
            throw duplicateCode(code);
        }
    }

    private static ConflictException duplicateCode(String code) {
        return new ConflictException("A carrier with code '" + code + "' already exists in this company.");
    }

    private static ConflictException duplicateTaxId(String taxIdType, String taxIdValue) {
        return new ConflictException(
                "A carrier with tax identification '" + taxIdType + " " + taxIdValue
                        + "' already exists in this company.");
    }

    private static void validateEmail(String email) {
        if (email != null && !EMAIL_SHAPE.matcher(email).matches()) {
            throw new InvalidRequestException("email is not a valid address.");
        }
    }

    private static String normalize(String value) {
        return value.trim().toUpperCase(Locale.ROOT);
    }

    private static String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    private static String normalizeEmail(String value) {
        return (value == null || value.isBlank()) ? null : value.trim().toLowerCase(Locale.ROOT);
    }

    /** The requested order (sortable properties only); by code when none was asked for. */
    private static List<PageQuery.SortTerm> order(PageQuery pageQuery) {
        List<PageQuery.SortTerm> terms = pageQuery.sortTerms(SORTABLE_PROPERTIES);
        return terms.isEmpty() ? List.of(new PageQuery.SortTerm("code", false)) : terms;
    }
}
