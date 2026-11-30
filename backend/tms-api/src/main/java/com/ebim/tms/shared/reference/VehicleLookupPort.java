package com.ebim.tms.shared.reference;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The one way {@code planning} resolves a vehicle and its effective capacity without depending on
 * {@code com.ebim.tms.fleet} (rule 10 in {@code docs/database/DATA_MODEL.md} section 13).
 *
 * <p>Implemented by {@code fleet.application.VehicleLookupService} rather than by an adapter in
 * {@code fleet.infrastructure}: resolving effective capacity is a fleet <em>rule</em>
 * ({@code EffectiveCapacityResolver}), not a repository translation, and rules live in the
 * application layer - the same split {@link OrderPlanningPort} documents.
 */
public interface VehicleLookupPort {

    /**
     * Resolves a vehicle that may be planned right now: same company, {@code active}, and
     * currently {@code AVAILABLE} (not in maintenance or out of service). Empty for anything
     * else, so planning answers 400/404 without ever learning why a vehicle of another company
     * does not exist.
     */
    Optional<VehicleCapacityReference> findAssignable(UUID vehicleId, UUID companyId);

    /**
     * Resolves every id in {@code ids} that belongs to {@code companyId}, active or not, in one
     * batched call - for read-only display of vehicles already referenced by a trip (a vehicle
     * deactivated after a plan was confirmed must still render), never for validating a new
     * assignment.
     */
    Map<UUID, VehicleCapacityReference> findAllInCompany(Set<UUID> ids, UUID companyId);

    /**
     * Every vehicle of this company that may be planned right now - the same three conditions
     * {@link #findAssignable} applies, for the whole fleet at once. This is what an automatic
     * planning engine is allowed to draw from: it proposes trips, so it needs the candidates, not
     * one vehicle a planner already picked.
     *
     * <p>Ordered by capacity, heaviest first, then by code. Not a presentation choice - a
     * proposal has to be reproducible, and "which truck did it pick first" must not depend on
     * what order the database happened to return rows in.
     */
    List<VehicleCapacityReference> findAssignableInCompany(UUID companyId);

    /**
     * Every active vehicle of this company, available or not, ordered by code - the choices when a
     * GPS device is mapped to a vehicle (V85): a truck in the workshop still carries its tracker.
     */
    List<VehicleCapacityReference> findActiveInCompany(UUID companyId);
}
