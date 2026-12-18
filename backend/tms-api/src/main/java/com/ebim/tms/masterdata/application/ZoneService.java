package com.ebim.tms.masterdata.application;

import com.ebim.tms.masterdata.application.port.ZoneStorePort;
import com.ebim.tms.masterdata.domain.Zone;
import com.ebim.tms.shared.api.ConflictException;
import com.ebim.tms.shared.api.PageQuery;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.audit.AuditActorProvider;
import com.ebim.tms.shared.security.CompanyScope;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Zone use cases. See {@code LocationService} for the {@link CompanyScope} contract this follows. */
@Service
public class ZoneService {

    private static final Set<String> SORTABLE_PROPERTIES = Set.of("code", "name", "active", "createdAt", "updatedAt");

    private final ZoneStorePort zoneStore;
    private final AuditActorProvider auditActorProvider;

    public ZoneService(ZoneStorePort zoneStore, AuditActorProvider auditActorProvider) {
        this.zoneStore = zoneStore;
        this.auditActorProvider = auditActorProvider;
    }

    @Transactional(readOnly = true)
    public PageResponse<ZoneView> list(CompanyScope scope, ZoneFilter filter, PageQuery pageQuery) {
        PageResponse<Zone> page = zoneStore.findPage(scope.companyId(), filter, order(pageQuery),
                pageQuery.pageNumber(), pageQuery.pageSize());
        List<ZoneView> content = page.content().stream().map(ZoneView::from).toList();
        return new PageResponse<>(content, pageQuery.pageNumber(), pageQuery.pageSize(), page.totalElements());
    }

    @Transactional(readOnly = true)
    public ZoneView get(CompanyScope scope, UUID id) {
        return ZoneView.from(find(scope, id));
    }

    @Transactional
    public ZoneView create(CompanyScope scope, ZoneRequest request) {
        String code = normalizeCode(request.code());
        if (zoneStore.existsByCompanyIdAndCode(scope.companyId(), code)) {
            throw duplicateCode(code);
        }

        UUID actorId = auditActorProvider.requireAppUserId();
        Zone zone = new Zone(scope.companyId(), code, request.name().trim(),
                blankToNull(request.description()), actorId);
        return ZoneView.from(saveOrConflict(zone, code));
    }

    @Transactional
    public ZoneView update(CompanyScope scope, UUID id, ZoneRequest request) {
        Zone zone = find(scope, id);
        String code = normalizeCode(request.code());
        if (zoneStore.existsByCompanyIdAndCodeAndIdNot(scope.companyId(), code, id)) {
            throw duplicateCode(code);
        }

        UUID actorId = auditActorProvider.requireAppUserId();
        zone.applyChanges(code, request.name().trim(), blankToNull(request.description()), actorId);
        return ZoneView.from(saveOrConflict(zone, code));
    }

    @Transactional
    public ZoneView activate(CompanyScope scope, UUID id) {
        Zone zone = find(scope, id);
        zone.activate(auditActorProvider.requireAppUserId());
        return ZoneView.from(zoneStore.save(zone));
    }

    @Transactional
    public ZoneView deactivate(CompanyScope scope, UUID id) {
        Zone zone = find(scope, id);
        zone.deactivate(auditActorProvider.requireAppUserId());
        return ZoneView.from(zoneStore.save(zone));
    }

    private Zone find(CompanyScope scope, UUID id) {
        return zoneStore.findByIdAndCompanyId(id, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Zone not found."));
    }

    private Zone saveOrConflict(Zone zone, String code) {
        try {
            return zoneStore.saveAndFlush(zone);
        } catch (DataIntegrityViolationException raced) {
            throw duplicateCode(code);
        }
    }

    private static ConflictException duplicateCode(String code) {
        return new ConflictException("A zone with code '" + code + "' already exists in this company.");
    }

    private static String normalizeCode(String code) {
        return code.trim().toUpperCase(Locale.ROOT);
    }

    private static String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    /** The requested order (sortable properties only); by code when none was asked for. */
    private static List<PageQuery.SortTerm> order(PageQuery pageQuery) {
        List<PageQuery.SortTerm> terms = pageQuery.sortTerms(SORTABLE_PROPERTIES);
        return terms.isEmpty() ? List.of(new PageQuery.SortTerm("code", false)) : terms;
    }
}
