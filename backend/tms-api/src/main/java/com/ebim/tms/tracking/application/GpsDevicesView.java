package com.ebim.tms.tracking.application;

import java.util.List;
import java.util.UUID;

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
public record GpsDevicesView(boolean ok, String errorKind, String error, List<Device> devices,
        List<VehicleOption> vehicles) {

    /**
     * @param seenByProvider the vendor listed it in this call (false: only a stored mapping)
     * @param suggestedVehicleId the auto-match by plate or name ({@code GpsDeviceMatcher}), when unique
     */
    public record Device(String externalDeviceId, String name, String licensePlate, UUID vehicleId,
            UUID suggestedVehicleId, boolean seenByProvider) {
    }

    public record VehicleOption(UUID id, String code, String licensePlate) {
    }
}
