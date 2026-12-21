package com.ebim.tms.masterdata.application;

import com.ebim.tms.masterdata.domain.Zone;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** API-facing view of a {@link Zone}, kept separate from the JPA entity (review chain rule). */
@DeclaredNullability
public record ZoneView(
        UUID id,
        String code,
        String name,
        @Nullable String description,
        boolean active,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {

    public static ZoneView from(Zone zone) {
        return new ZoneView(zone.id(), zone.code(), zone.name(), zone.description(), zone.active(),
                zone.createdAt(), zone.updatedAt());
    }
}
