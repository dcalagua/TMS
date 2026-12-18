package com.ebim.tms.audit.application.port;

import com.ebim.tms.audit.application.AuditFilter;
import com.ebim.tms.audit.domain.AuditEvent;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import java.util.List;
import java.util.UUID;

/**
 * Where the audit trail is kept ({@code tms.audit_event}, append-only: V22 revokes UPDATE and DELETE
 * from the runtime role, so this port has no way to change an entry either). Implemented in
 * {@code infrastructure} over the JPA repository.
 */
public interface AuditEventStorePort {

    /** Appends one entry, in the caller's transaction. */
    AuditEvent save(AuditEvent event);

    /**
     * One page of a company's trail that matches the filter, in the order given. The company is a
     * separate argument, never a filter field, so the tenant predicate cannot be left off by
     * forgetting to set something; the order (allow-list, default, tie-breaker) is the service's
     * decision and the store only runs it.
     */
    PageResponse<AuditEvent> findPage(UUID companyId, AuditFilter filter, List<SortTerm> order, int page, int size);
}
