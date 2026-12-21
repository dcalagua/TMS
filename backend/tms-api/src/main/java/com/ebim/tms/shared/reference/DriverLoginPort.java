package com.ebim.tms.shared.reference;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * The app login linked to a fleet driver (ADR-044), answered by {@code iam}, which owns
 * {@code tms.membership}. The fleet module asks it to show «Usuario de la app» on the drivers screen and to
 * refuse moving a linked driver to another carrier; it never reads the membership itself.
 */
public interface DriverLoginPort {

    /**
     * The login of a driver: the membership that is that driver in the company and the person behind it.
     *
     * @param active the membership and the person are both active - false for a revoked login, which is
     *     still shown so an administrator sees why the phone stopped working
     */
    @DeclaredNullability
    record DriverLogin(UUID membershipId, UUID appUserId, String fullName, String email, boolean active) {
    }

    /** The login of each of these drivers that has one, active first; drivers with none are absent. */
    Map<UUID, DriverLogin> loginsOf(Collection<UUID> driverIds, UUID companyId);
}
