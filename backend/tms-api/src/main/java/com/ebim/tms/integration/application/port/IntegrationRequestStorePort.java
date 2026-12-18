package com.ebim.tms.integration.application.port;

import com.ebim.tms.integration.domain.IntegrationRequest;
import com.ebim.tms.integration.domain.IntegrationRequestStatus;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The integration inbox ({@code tms.integration_request}). Every finder is company-scoped: the inbox is tenant
 * data. Implemented in {@code infrastructure} over the JPA repository, with the repository's method names.
 */
public interface IntegrationRequestStorePort {

    Optional<IntegrationRequest> findByCompanyIdAndIntegrationClientIdAndOperationAndIdempotencyKey(
            UUID companyId, UUID integrationClientId, String operation, String idempotencyKey);

    IntegrationRequest saveAndFlush(IntegrationRequest request);

    /** How many deliveries arrived in each state since {@code since}, grouped in SQL. */
    List<RequestStatusCount> countByStatusSince(UUID companyId, OffsetDateTime since);

    /**
     * One page of the company's inbox, in the order given; only one credential's deliveries when
     * {@code integrationClientId} is not null (the caller has already checked it is the company's).
     */
    PageResponse<IntegrationRequest> findPage(UUID companyId, UUID integrationClientId, List<SortTerm> order,
            int page, int size);

    /** One row of {@link #countByStatusSince}: a Spring Data interface projection, declared here. */
    interface RequestStatusCount {
        IntegrationRequestStatus getStatus();

        long getRequestCount();
    }
}
