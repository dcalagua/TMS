package com.ebim.tms.tracking.application;

import com.ebim.tms.shared.openapi.DeclaredNullability;
import com.ebim.tms.tracking.domain.GpsProviderException;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The devices of a GPS connection beside this company's vehicles, for the mapping screen (V85).
 *
 * @param ok false when the vendor could not be asked («Probar conexión» failed): {@code errorKind}
 *     ({@code AUTH}, {@code RATE_LIMITED}, {@code UNAVAILABLE}) and {@code error} say why, and
 *     {@code devices} still lists what is already mapped
 * @param devices the vendor's devices (live, for a polled vendor) merged with the stored mappings
 * @param vehicles this company's active vehicles - the choices for a mapping, so this screen needs no
 *     fleet permission of its own
 */
@DeclaredNullability
public record GpsDevicesView(boolean ok, GpsProviderException.@Nullable Kind errorKind, @Nullable String error,
        List<Device> devices, List<VehicleOption> vehicles) {

    /**
     * @param seenByProvider the vendor listed it in this call (false: only a stored mapping)
     * @param suggestedVehicleId the auto-match by plate or name ({@code GpsDeviceMatcher}), when unique
     */
    @DeclaredNullability
    public record Device(String externalDeviceId, @Nullable String name, @Nullable String licensePlate,
            @Nullable UUID vehicleId, @Nullable UUID suggestedVehicleId, boolean seenByProvider) {
    }

    @DeclaredNullability
    public record VehicleOption(UUID id, String code, String licensePlate) {
    }
}
