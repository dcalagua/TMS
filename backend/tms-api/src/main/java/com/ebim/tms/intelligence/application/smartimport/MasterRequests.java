package com.ebim.tms.intelligence.application.smartimport;

import com.ebim.tms.fleet.application.DriverRequest;
import com.ebim.tms.fleet.application.VehicleRequest;
import com.ebim.tms.fleet.domain.VehicleAvailabilityStatus;
import com.ebim.tms.masterdata.application.LocationRequest;
import com.ebim.tms.masterdata.domain.LocationRole;
import com.ebim.tms.masterdata.domain.LocationType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Canonical row values -> the owning module's own request record ({@link LocationRequest},
 * {@link VehicleRequest}, {@link DriverRequest}). The preview validates these very objects with the
 * modules' Bean Validation constraints and the commit hands them to the modules' {@code create}, so
 * the two cannot disagree about what a row means.
 */
final class MasterRequests {

    /** The code pattern every master shares (see {@code LocationRequest}). */
    static final String CODE_PATTERN = "^[A-Za-z0-9][A-Za-z0-9_-]{0,31}$";

    private static final Map<String, String> COUNTRIES = Map.ofEntries(
            Map.entry("peru", "PE"), Map.entry("chile", "CL"), Map.entry("ecuador", "EC"),
            Map.entry("colombia", "CO"), Map.entry("bolivia", "BO"), Map.entry("mexico", "MX"),
            Map.entry("argentina", "AR"), Map.entry("uruguay", "UY"), Map.entry("paraguay", "PY"),
            Map.entry("panama", "PA"), Map.entry("costarica", "CR"), Map.entry("guatemala", "GT"),
            Map.entry("brasil", "BR"), Map.entry("brazil", "BR"));

    /**
     * What a row needs besides its own values.
     *
     * @param fileHash       namespace of the codes TMS generates for rows without one
     * @param defaultCountry the company's default country (V34)
     * @param timeZone       the company's zone
     * @param sourceSystem   the {@code externalSystem} written beside an external reference
     * @param snapshot       the company's zones, vehicle types and carriers by code
     */
    record Context(String fileHash, String defaultCountry, String timeZone, String sourceSystem,
            ExistingMasters.Snapshot snapshot) {
    }

    private MasterRequests() {
    }

    /** "IMP-3FA2C1D4-12": stable for a file and a row, so importing the same file twice is a no-op. */
    static String generatedCode(String fileHash, int rowNumber) {
        String prefix = fileHash == null || fileHash.length() < 8 ? "00000000" : fileHash.substring(0, 8);
        return "IMP-" + prefix.toUpperCase(Locale.ROOT) + "-" + rowNumber;
    }

    /** The row's code: its own, else one derived from the plate / document / file and row. */
    static String codeOf(SmartImportTarget target, Map<String, String> values, String fileHash, int rowNumber) {
        String key = target == SmartImportTarget.ORDERS ? "externalReference" : "code";
        String own = values.get(key);
        if (!CellValues.isBlank(own)) {
            return own.strip();
        }
        String derived = switch (target) {
            case VEHICLES -> values.getOrDefault("licensePlate", "").toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9-]", "");
            case DRIVERS -> ExistingMasters.documentKey(values.get("documentNumber"));
            default -> "";
        };
        return !derived.isEmpty() && derived.matches(CODE_PATTERN) ? derived : generatedCode(fileHash, rowNumber);
    }

    static LocationRequest location(SmartImportTarget target, Map<String, String> values, int rowNumber,
            Context context) {
        String code = codeOf(target, values, context.fileHash(), rowNumber);
        LocationType type = enumOrNull(LocationType.class, values.get("type"));
        Set<LocationRole> roles = new LinkedHashSet<>();
        for (String role : values.getOrDefault("roles", "").split(",")) {
            LocationRole parsed = enumOrNull(LocationRole.class, role);
            if (parsed != null) {
                roles.add(parsed);
            }
        }
        String externalReference = blankToNull(values.get("externalReference"));
        return new LocationRequest(code, values.get("name"), type, roles, blankToNull(values.get("address")),
                blankToNull(values.get("addressReference")), blankToNull(values.get("district")),
                blankToNull(values.get("province")), blankToNull(values.get("department")),
                country(values.get("country"), context.defaultCountry()),
                context.timeZone() == null || context.timeZone().isBlank() ? "America/Lima" : context.timeZone(),
                decimal(values.get("latitude")), decimal(values.get("longitude")),
                context.snapshot().zoneIds().get(ExistingMasters.upper(values.get("zoneCode"))),
                values.containsKey("serviceTimeMinutes") ? Integer.valueOf(values.get("serviceTimeMinutes")) : 0,
                externalReference == null ? null : context.sourceSystem(), externalReference,
                blankToNull(values.get("contactName")), blankToNull(values.get("contactPhone")),
                deliveryInstructions(values), null, null, blankToNull(values.get("contactEmail")));
    }

    static VehicleRequest vehicle(Map<String, String> values, int rowNumber, Context context) {
        String code = codeOf(SmartImportTarget.VEHICLES, values, context.fileHash(), rowNumber);
        String plate = values.get("licensePlate") == null ? null
                : values.get("licensePlate").toUpperCase(Locale.ROOT).replace(" ", "");
        VehicleAvailabilityStatus status = enumOrNull(VehicleAvailabilityStatus.class, values.get("availabilityStatus"));
        return new VehicleRequest(code, plate, context.snapshot().carrierIds().get(ExistingMasters.upper(values.get("carrierCode"))),
                context.snapshot().vehicleTypeIds().get(ExistingMasters.upper(values.get("vehicleTypeCode"))),
                positiveOrNull(values.get("maxWeightOverrideKg")), positiveOrNull(values.get("maxVolumeOverrideM3")),
                values.containsKey("maxPalletsOverride") ? Integer.valueOf(values.get("maxPalletsOverride")) : null,
                status == null ? VehicleAvailabilityStatus.AVAILABLE : status, blankToNull(values.get("externalReference")));
    }

    static DriverRequest driver(Map<String, String> values, int rowNumber, Context context) {
        String code = codeOf(SmartImportTarget.DRIVERS, values, context.fileHash(), rowNumber);
        return new DriverRequest(code, values.get("firstName"), values.get("lastName"), values.get("documentType"),
                values.get("documentNumber"), blankToNull(values.get("phone")), values.get("licenseNumber"),
                blankToNull(values.get("licenseCategory")),
                values.containsKey("licenseExpiresOn") ? LocalDate.parse(values.get("licenseExpiresOn")) : null,
                context.snapshot().carrierIds().get(ExistingMasters.upper(values.get("carrierCode"))));
    }

    /**
     * A location has no receiving window of its own - TMS keeps the window on the order (V11). The
     * usual hours a migrated file carries are not thrown away: they go into the delivery instructions
     * the carrier reads at the stop, «Horario de recepción 08:00-12:00».
     */
    static String deliveryInstructions(Map<String, String> values) {
        List<String> parts = new ArrayList<>();
        String start = values.get("windowStart");
        String end = values.get("windowEnd");
        if (start != null || end != null) {
            parts.add("Horario de recepción " + (start == null ? "?" : start) + "-" + (end == null ? "?" : end));
        }
        String notes = blankToNull(values.get("deliveryInstructions"));
        if (notes != null) {
            parts.add(notes);
        }
        return parts.isEmpty() ? null : String.join(". ", parts);
    }

    static String country(String raw, String fallback) {
        if (CellValues.isBlank(raw)) {
            return fallback == null || fallback.isBlank() ? "PE" : fallback;
        }
        String text = raw.strip();
        if (text.length() == 2) {
            return text.toUpperCase(Locale.ROOT);
        }
        return COUNTRIES.getOrDefault(CellValues.headerKey(text), text);
    }

    static BigDecimal decimal(String value) {
        return CellValues.isBlank(value) ? null : new BigDecimal(value);
    }

    private static BigDecimal positiveOrNull(String value) {
        return CellValues.isBlank(value) ? null : new BigDecimal(value);
    }

    static <E extends Enum<E>> E enumOrNull(Class<E> type, String value) {
        if (CellValues.isBlank(value)) {
            return null;
        }
        try {
            return Enum.valueOf(type, value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }

    static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
