package com.ebim.tms.iam.infrastructure;

import com.ebim.tms.shared.reference.DriverLoginPort;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** {@code iam}'s answer to {@link DriverLoginPort} (ADR-044): one batched read of the memberships. */
@Component
public class DriverLoginAdapter implements DriverLoginPort {

    private final UserAdministrationRepository repository;

    public DriverLoginAdapter(UserAdministrationRepository repository) {
        this.repository = repository;
    }

    @Override
    public Map<UUID, DriverLogin> loginsOf(Collection<UUID> driverIds, UUID companyId) {
        Map<UUID, DriverLogin> logins = new LinkedHashMap<>();
        repository.linkedUsersOfDrivers(companyId, driverIds).forEach((driverId, row) -> logins.put(driverId,
                new DriverLogin(row.membershipId(), row.appUserId(), row.fullName(), row.email(), row.active())));
        return logins;
    }
}
