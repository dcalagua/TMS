package com.ebim.tms.tracking.application;

import java.util.List;

/**
 * What became of a batch of vendor positions (V85). Every received position lands in exactly one
 * bucket; only {@code recorded} were stored.
 *
 * @param unknownDevices positions of devices this connection has never mapped
 * @param unmappedDevices positions of devices listed but without a vehicle
 * @param notOnRoad positions of mapped vehicles with no trip {@code IN_TRANSIT}: dropped, never stored
 *     (ADR-033 section 5 - TMS does not keep where a truck is off duty)
 * @param errors the first refusals, with the index of the item, for a vendor debugging its mapping
 */
public record GpsRelayResult(int received, int recorded, int duplicates, int thinned, int stale, int invalid,
        int unknownDevices, int unmappedDevices, int notOnRoad, List<ItemError> errors) {

    public record ItemError(int index, String reason) {
    }

    public static GpsRelayResult empty() {
        return new GpsRelayResult(0, 0, 0, 0, 0, 0, 0, 0, 0, List.of());
    }
}
