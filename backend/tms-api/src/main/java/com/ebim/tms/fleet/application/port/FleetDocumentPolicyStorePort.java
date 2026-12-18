package com.ebim.tms.fleet.application.port;

import com.ebim.tms.fleet.domain.FleetDocumentPolicy;
import java.util.List;
import java.util.UUID;

/**
 * Where a company's fleet document policies are kept. Implemented in {@code infrastructure} over the JPA
 * repository; the method names are the repository's on purpose, so the query each one runs is obvious from
 * the call site.
 */
public interface FleetDocumentPolicyStorePort {

    List<FleetDocumentPolicy> findByCompanyId(UUID companyId);

    FleetDocumentPolicy save(FleetDocumentPolicy entity);
}
