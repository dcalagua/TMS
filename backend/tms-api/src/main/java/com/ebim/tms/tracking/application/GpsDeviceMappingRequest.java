package com.ebim.tms.tracking.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * The whole device list of a connection, replacing what is stored (V85). A device left out is
 * forgotten; {@code vehicleId} null keeps the device listed but unmapped.
 */
public record GpsDeviceMappingRequest(@NotNull @Size(max = 2000) List<@Valid Item> devices) {

    public record Item(@NotBlank @Size(max = 128) String externalDeviceId, @Size(max = 160) String externalDeviceName,
            UUID vehicleId) {
    }
}
