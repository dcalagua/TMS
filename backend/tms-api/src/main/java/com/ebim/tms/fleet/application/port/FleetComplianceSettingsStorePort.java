package com.ebim.tms.fleet.application.port;

import com.ebim.tms.fleet.domain.FleetComplianceSettings;
import java.util.Optional;
import java.util.UUID;

/**
 * Where a company's fleet compliance settings are kept. Implemented in {@code infrastructure} over the JPA
 * repository; the method names are the repository's on purpose, so the query each one runs is obvious from
 * the call site.
 */
public interface FleetComplianceSettingsStorePort {

    Optional<FleetComplianceSettings> findByCompanyId(UUID companyId);

    FleetComplianceSettings save(FleetComplianceSettings entity);
}
