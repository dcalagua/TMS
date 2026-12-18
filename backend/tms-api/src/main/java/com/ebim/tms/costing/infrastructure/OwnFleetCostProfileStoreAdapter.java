package com.ebim.tms.costing.infrastructure;

import com.ebim.tms.costing.application.port.OwnFleetCostProfileStorePort;
import com.ebim.tms.costing.domain.OwnFleetCostProfile;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link OwnFleetCostProfileStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class OwnFleetCostProfileStoreAdapter implements OwnFleetCostProfileStorePort {

    private final OwnFleetCostProfileRepository profiles;

    public OwnFleetCostProfileStoreAdapter(OwnFleetCostProfileRepository profiles) {
        this.profiles = profiles;
    }

    @Override
    public Optional<OwnFleetCostProfile> findByIdAndCompanyId(UUID id, UUID companyId) {
        return profiles.findByIdAndCompanyId(id, companyId);
    }

    @Override
    public List<OwnFleetCostProfile> findByCompanyIdOrderByEffectiveFromDesc(UUID companyId) {
        return profiles.findByCompanyIdOrderByEffectiveFromDesc(companyId);
    }

    @Override
    public List<OwnFleetCostProfile> findCandidates(UUID companyId, UUID vehicleId, UUID vehicleTypeId) {
        return profiles.findCandidates(companyId, vehicleId, vehicleTypeId);
    }

    @Override
    public OwnFleetCostProfile saveAndFlush(OwnFleetCostProfile profile) {
        return profiles.saveAndFlush(profile);
    }
}
