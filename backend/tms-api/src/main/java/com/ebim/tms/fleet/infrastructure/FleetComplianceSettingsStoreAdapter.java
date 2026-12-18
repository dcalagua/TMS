package com.ebim.tms.fleet.infrastructure;

import com.ebim.tms.fleet.application.port.FleetComplianceSettingsStorePort;
import com.ebim.tms.fleet.domain.FleetComplianceSettings;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@link FleetComplianceSettingsStorePort} over Spring Data: a pass-through (J-02). */
@Component
public class FleetComplianceSettingsStoreAdapter implements FleetComplianceSettingsStorePort {

    private final FleetComplianceSettingsRepository settings;

    public FleetComplianceSettingsStoreAdapter(FleetComplianceSettingsRepository settings) {
        this.settings = settings;
    }

    @Override
    public Optional<FleetComplianceSettings> findByCompanyId(UUID companyId) {
        return settings.findByCompanyId(companyId);
    }

    @Override
    public FleetComplianceSettings save(FleetComplianceSettings entity) {
        return settings.save(entity);
    }
}
