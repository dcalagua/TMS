package com.ebim.tms.costing.application.port;

import com.ebim.tms.costing.domain.OwnFleetCostProfile;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where own-fleet cost profiles are kept. Implemented in {@code infrastructure} over the JPA repository,
 * with its method names; every finder is company-scoped.
 */
public interface OwnFleetCostProfileStorePort {

    Optional<OwnFleetCostProfile> findByIdAndCompanyId(UUID id, UUID companyId);

    List<OwnFleetCostProfile> findByCompanyIdOrderByEffectiveFromDesc(UUID companyId);

    /**
     * The candidates for one truck: its own profiles and its type's, in one read. Precedence between
     * them is {@code OwnFleetProfileResolver}'s, deliberately not an {@code ORDER BY}.
     */
    List<OwnFleetCostProfile> findCandidates(UUID companyId, UUID vehicleId, UUID vehicleTypeId);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    OwnFleetCostProfile saveAndFlush(OwnFleetCostProfile profile);
}
