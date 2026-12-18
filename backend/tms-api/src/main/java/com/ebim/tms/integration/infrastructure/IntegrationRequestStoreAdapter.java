package com.ebim.tms.integration.infrastructure;

import com.ebim.tms.integration.application.port.IntegrationRequestStorePort;
import com.ebim.tms.integration.domain.IntegrationRequest;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.persistence.SpringDataPages;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

/** {@link IntegrationRequestStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class IntegrationRequestStoreAdapter implements IntegrationRequestStorePort {

    private final IntegrationRequestRepository requests;

    public IntegrationRequestStoreAdapter(IntegrationRequestRepository requests) {
        this.requests = requests;
    }

    @Override
    public Optional<IntegrationRequest> findByCompanyIdAndIntegrationClientIdAndOperationAndIdempotencyKey(
            UUID companyId, UUID integrationClientId, String operation, String idempotencyKey) {
        return requests.findByCompanyIdAndIntegrationClientIdAndOperationAndIdempotencyKey(companyId,
                integrationClientId, operation, idempotencyKey);
    }

    @Override
    public IntegrationRequest saveAndFlush(IntegrationRequest request) {
        return requests.saveAndFlush(request);
    }

    @Override
    public List<RequestStatusCount> countByStatusSince(UUID companyId, OffsetDateTime since) {
        return requests.countByStatusSince(companyId, since);
    }

    @Override
    public PageResponse<IntegrationRequest> findPage(UUID companyId, UUID integrationClientId,
            List<SortTerm> order, int page, int size) {
        PageRequest request = SpringDataPages.request(page, size, order);
        Page<IntegrationRequest> found = integrationClientId == null
                ? requests.findByCompanyId(companyId, request)
                : requests.findByCompanyIdAndIntegrationClientId(companyId, integrationClientId, request);
        return SpringDataPages.response(found, page, size);
    }
}
