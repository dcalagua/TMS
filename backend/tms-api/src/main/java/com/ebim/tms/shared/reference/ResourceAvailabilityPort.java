package com.ebim.tms.shared.reference;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Whether a vehicle or a driver may work at a given moment (migration V42).
 *
 * <p>The fleet module owns the answer; {@code planning} asks the question. The port exists for the
 * reason every other one in this package does - a shipment must not reach into
 * {@code tms.resource_unavailability}, and ArchUnit enforces that it cannot.
 *
 * <p>Deliberately narrow: one question, "is anything blocking these two right now", answered with
 * the first block found rather than all of them. A dispatcher stopped at the gate needs the reason
 * the truck is not going, and a list of every future workshop booking is not it.
 */
public interface ResourceAvailabilityPort {

    /**
     * The block stopping this vehicle or this driver at {@code at}, if there is one.
     *
     * @param vehicleId may be null - a shipment without one is checked for its driver alone
     * @param driverId  may be null, which is the ordinary case before a driver is named
     * @return empty when both are free, or when both are null
     */
    Optional<ResourceBlock> findBlock(UUID companyId, UUID vehicleId, UUID driverId, OffsetDateTime at);

    /**
     * One question of {@link #findBlocks}: may this vehicle and this driver work at {@code at}.
     *
     * @param key the caller's own identifier for the answer - the shipment, for the control tower
     */
    record ResourceCheck(UUID key, UUID vehicleId, UUID driverId, OffsetDateTime at) {
    }

    /**
     * {@link #findBlock} for many shipments at once (workstream E2): the control tower asks it for
     * every shipment of the day awaiting departure, and asking one at a time was one query per
     * shipment - 300 on a full fleet, on the screen that refreshes every minute.
     *
     * <p>The answer for each check is exactly what {@link #findBlock} would give for it. The
     * default asks one at a time; the fleet module answers in one query.
     *
     * @return the block per {@link ResourceCheck#key()}; a key with no block is absent
     */
    default Map<UUID, ResourceBlock> findBlocks(UUID companyId, Collection<ResourceCheck> checks) {
        Map<UUID, ResourceBlock> blocks = new LinkedHashMap<>();
        for (ResourceCheck check : checks) {
            findBlock(companyId, check.vehicleId(), check.driverId(), check.at())
                    .ifPresent(block -> blocks.put(check.key(), block));
        }
        return blocks;
    }
}
