package com.ebim.tms.rates.application.port;

import com.ebim.tms.rates.domain.TripCost;
import java.util.Optional;
import java.util.UUID;

/**
 * Where a trip's estimated and actual cost is kept. Implemented in {@code infrastructure} over the JPA
 * repository, with its method names; every finder is company-scoped.
 */
public interface TripCostStorePort {

    Optional<TripCost> findByTripIdAndCompanyId(UUID tripId, UUID companyId);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    TripCost saveAndFlush(TripCost cost);
}
