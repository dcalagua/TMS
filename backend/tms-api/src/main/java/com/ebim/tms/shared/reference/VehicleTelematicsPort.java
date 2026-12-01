package com.ebim.tms.shared.reference;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/**
 * Which of a company's vehicles carry a telematics device: a {@code tms.gps_device_mapping} row tied to
 * the vehicle on an enabled {@code tms.gps_provider_connection} (V85, ADR-007 addendum).
 *
 * <p>Read by the office (live fleet map) to tell a truck that has its own GPS from one that is only seen
 * through the driver's phone. A carrier-portal session never sees a shipper's telematics accounts (V85's
 * restrictive {@code p_carrier_scope}), so under that session the answer is always empty - the portal
 * reads whether a GPS feed is <em>reporting</em> from the trip's positions instead.
 */
public interface VehicleTelematicsPort {

    /** The subset of {@code vehicleIds} with a mapped device on an enabled connection. Never null. */
    Set<UUID> vehiclesWithGps(UUID companyId, Collection<UUID> vehicleIds);
}
