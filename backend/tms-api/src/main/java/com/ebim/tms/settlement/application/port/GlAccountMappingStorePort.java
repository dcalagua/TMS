package com.ebim.tms.settlement.application.port;

import com.ebim.tms.settlement.domain.GlAccountMapping;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where GL account mappings are kept ({@code tms.gl_account_mapping}). Implemented in {@code
 * infrastructure} over the JPA repository; the method names are the repository's on purpose, so the query
 * each one runs is obvious from the call site.
 */
public interface GlAccountMappingStorePort {

    List<GlAccountMapping> findByCompanyIdAndActiveTrue(UUID companyId);

    List<GlAccountMapping> findByCompanyIdOrderByConceptAscScopeTypeAscCreatedAtAsc(UUID companyId);

    Optional<GlAccountMapping> findByIdAndCompanyId(UUID id, UUID companyId);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    GlAccountMapping saveAndFlush(GlAccountMapping entity);
}
