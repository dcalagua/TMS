package com.ebim.tms.tracking.domain;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Suggests which TMS vehicle a vendor device is, for «Auto-asignar» on the mapping screen (V85).
 *
 * <p>Plates are compared with everything but letters and digits removed and in upper case, because
 * vendors write "ABC-123", "abc 123" and "ABC123" for the same truck. In order:
 * <ol>
 *   <li>the vendor's own plate field equals the vehicle's plate;</li>
 *   <li>the device name contains the vehicle's plate (fleet managers name units after the plate);</li>
 *   <li>the device name equals the vehicle's code.</li>
 * </ol>
 * A rule that matches more than one vehicle suggests nothing: a wrong suggestion accepted in bulk is
 * a truck drawn where another one is.
 */
public final class GpsDeviceMatcher {

    /** Shorter normalised plates are too ambiguous to look for inside a name. */
    private static final int MIN_PLATE_IN_NAME = 5;

    private GpsDeviceMatcher() {
    }

    public record Candidate(UUID vehicleId, String code, String licensePlate) {
    }

    public static UUID suggest(String deviceName, String devicePlate, List<Candidate> vehicles) {
        String plate = normalise(devicePlate);
        String name = normalise(deviceName);
        if (!plate.isEmpty()) {
            UUID byPlate = unique(vehicles.stream().filter(v -> normalise(v.licensePlate()).equals(plate)).toList());
            if (byPlate != null) {
                return byPlate;
            }
        }
        if (!name.isEmpty()) {
            UUID byNamePlate = unique(vehicles.stream().filter(v -> {
                String candidate = normalise(v.licensePlate());
                return candidate.length() >= MIN_PLATE_IN_NAME && name.contains(candidate);
            }).toList());
            if (byNamePlate != null) {
                return byNamePlate;
            }
            return unique(vehicles.stream().filter(v -> normalise(v.code()).equals(name)).toList());
        }
        return null;
    }

    public static String normalise(String value) {
        if (value == null) {
            return "";
        }
        return value.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    private static UUID unique(List<Candidate> matches) {
        return matches.size() == 1 ? matches.getFirst().vehicleId() : null;
    }
}
