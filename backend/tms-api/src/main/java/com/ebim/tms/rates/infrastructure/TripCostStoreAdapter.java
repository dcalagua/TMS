package com.ebim.tms.rates.infrastructure;

import com.ebim.tms.rates.application.port.TripCostStorePort;
import com.ebim.tms.rates.domain.TripCost;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link TripCostStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class TripCostStoreAdapter implements TripCostStorePort {

    private final TripCostRepository tripCosts;

    public TripCostStoreAdapter(TripCostRepository tripCosts) {
        this.tripCosts = tripCosts;
    }

    @Override
    public Optional<TripCost> findByTripIdAndCompanyId(UUID tripId, UUID companyId) {
        return tripCosts.findByTripIdAndCompanyId(tripId, companyId);
    }

    @Override
    public TripCost saveAndFlush(TripCost cost) {
        return tripCosts.saveAndFlush(cost);
    }
}
