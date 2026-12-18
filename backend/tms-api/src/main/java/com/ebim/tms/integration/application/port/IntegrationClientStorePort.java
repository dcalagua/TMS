package com.ebim.tms.integration.application.port;

import com.ebim.tms.integration.domain.IntegrationClient;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where integration credentials are kept ({@code tms.integration_client}). Implemented in {@code infrastructure}
 * over the JPA repository; the method names are the repository's, so the query each one runs is obvious from the
 * call site.
 */
public interface IntegrationClientStorePort {

    /**
     * The <em>authentication</em> lookup: no company predicate, and there cannot be one - it runs before any
     * tenant is known, to decide which one the request is in. Every other finder is company-scoped.
     */
    Optional<IntegrationClient> findByClientId(String clientId);

    Optional<IntegrationClient> findByIdAndCompanyId(UUID id, UUID companyId);

    boolean existsByCompanyIdAndName(UUID companyId, String name);

    boolean existsByCompanyIdAndNameAndIdNot(UUID companyId, String name, UUID id);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    IntegrationClient saveAndFlush(IntegrationClient client);

    /** One page of the company's credentials, in the order given (the service's decision). */
    PageResponse<IntegrationClient> findPage(UUID companyId, List<SortTerm> order, int page, int size);
}
