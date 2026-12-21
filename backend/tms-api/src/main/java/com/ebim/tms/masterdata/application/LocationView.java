package com.ebim.tms.masterdata.application;

import com.ebim.tms.masterdata.domain.Location;
import com.ebim.tms.masterdata.domain.LocationRole;
import com.ebim.tms.masterdata.domain.LocationType;
import com.ebim.tms.masterdata.domain.Zone;
import com.ebim.tms.shared.geocoding.GeoPrecision;
import com.ebim.tms.shared.geocoding.GeoSource;
import com.ebim.tms.shared.openapi.DeclaredNullability;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * API-facing view of a {@link Location}, kept separate from the JPA entity (review chain rule).
 *
 * <p>There is no {@code originId}/{@code destinationId} any more. V14 exposed them because
 * {@code tms.transport_order} and friends still referenced the compatibility projections and a
 * client needed the projection's id to point at this place. V23 repointed all six foreign keys
 * at {@code tms.location}, so {@link #id()} is the only id a place has - which is the entire
 * claim of the model: one physical record, used from either end of a movement.
 */
@DeclaredNullability
public record LocationView(
        UUID id,
        String code,
        String name,
        LocationType type,
        List<LocationRole> roles,
        @Nullable String address,
        @Nullable String addressReference,
        @Nullable String district,
        @Nullable String province,
        @Nullable String department,
        String country,
        String timeZone,
        @Nullable BigDecimal latitude,
        @Nullable BigDecimal longitude,
        @Nullable UUID zoneId,
        @Nullable String zoneCode,
        @Nullable String zoneName,
        int serviceTimeMinutes,
        /**
         * The radius of this place's geofence, in metres, or null when it has none (migration V43).
         * Read-only here: it is set through its own endpoint, because it is configured once when
         * the site is set up rather than edited alongside an address.
         */
        @Nullable Integer geofenceRadiusM,
        @Nullable String externalSystem,
        @Nullable String externalReference,
        /** Who receives here, their phone and what the driver must know on arrival (V75), or null. */
        @Nullable String contactName,
        @Nullable String contactPhone,
        @Nullable String deliveryInstructions,
        /** Where the receiver gets customer notices by email (V86), or null. */
        @Nullable String contactEmail,
        /**
         * How the coordinates were obtained (V79): MANUAL, GEOCODED or FIELD_CAPTURED, or null
         * when not recorded. {@code geoPrecision} is set for a geocoded or captured point only.
         */
        @Nullable GeoSource geoSource,
        @Nullable GeoPrecision geoPrecision,
        @Nullable OffsetDateTime geocodedAt,
        boolean active,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {

    /**
     * @param zone the location's zone, already resolved by the caller (batched for lists) -
     *     {@code null} when the location has no zone, so a list page costs one zone query rather
     *     than one per row
     */
    public static LocationView from(Location location, Zone zone) {
        return new LocationView(location.id(), location.code(), location.name(), location.type(),
                List.copyOf(location.roles()), location.address(), location.addressReference(),
                location.district(), location.province(), location.department(), location.country(),
                location.timeZone(), location.latitude(), location.longitude(), location.zoneId(),
                zone == null ? null : zone.code(), zone == null ? null : zone.name(),
                location.serviceTimeMinutes(), location.geofenceRadiusM(), location.externalSystem(),
                location.externalReference(), location.contactName(), location.contactPhone(),
                location.deliveryInstructions(), location.contactEmail(),
                location.geoSource(), location.geoPrecision(), location.geocodedAt(),
                location.active(), location.createdAt(), location.updatedAt());
    }
}
