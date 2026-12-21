package com.ebim.tms.fleet.application;

import com.ebim.tms.fleet.domain.ResourceUnavailability;
import com.ebim.tms.fleet.domain.UnavailabilityReason;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One window in which a vehicle or a driver cannot work (migration V42). */
@DeclaredNullability
public record UnavailabilityView(
        UUID id,
        @Nullable UUID vehicleId,
        @Nullable UUID driverId,
        UnavailabilityReason reason,
        OffsetDateTime startsAt,
        OffsetDateTime endsAt,
        @Nullable String notes) {

    public static UnavailabilityView of(ResourceUnavailability block) {
        return new UnavailabilityView(block.id(), block.vehicleId(), block.driverId(), block.reason(),
                block.startsAt(), block.endsAt(), block.notes());
    }
}
