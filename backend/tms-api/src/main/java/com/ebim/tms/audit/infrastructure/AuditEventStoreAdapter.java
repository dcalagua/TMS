package com.ebim.tms.audit.infrastructure;

import com.ebim.tms.audit.application.AuditFilter;
import com.ebim.tms.audit.application.port.AuditEventStorePort;
import com.ebim.tms.audit.domain.AuditEvent;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.persistence.SpringDataPages;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;

/**
 * {@link AuditEventStorePort} over Spring Data: the filter becomes {@link AuditEventSpecifications}, the
 * order a {@code Sort}. Spring Data's vocabulary stays here; the application sees an interface of its
 * own (J-02).
 */
@Component
public class AuditEventStoreAdapter implements AuditEventStorePort {

    private final AuditEventRepository events;

    public AuditEventStoreAdapter(AuditEventRepository events) {
        this.events = events;
    }

    @Override
    public AuditEvent save(AuditEvent event) {
        return events.save(event);
    }

    @Override
    public PageResponse<AuditEvent> findPage(UUID companyId, AuditFilter filter, List<SortTerm> order, int page,
            int size) {
        Page<AuditEvent> found = events.findAll(AuditEventSpecifications.matching(companyId, filter),
                SpringDataPages.request(page, size, order));
        return SpringDataPages.response(found, page, size);
    }
}
