package com.ebim.tms.intelligence.application.smartimport;

import com.ebim.tms.fleet.domain.VehicleAvailabilityStatus;
import com.ebim.tms.masterdata.domain.LocationRole;
import com.ebim.tms.masterdata.domain.LocationType;
import com.ebim.tms.orders.domain.OrderPriority;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The fields each {@link SmartImportTarget} accepts. The keys are the owning module's own names
 * (its request record and import template), so a mapping reads the same as the master's form.
 *
 * <p>This is the "target schema" a proposed mapping is validated against: a field that is not
 * listed here does not exist, whatever the model said.
 */
public final class SmartImportSchema {

    private static final List<String> LOCATION_TYPES =
            Arrays.stream(LocationType.values()).map(Enum::name).toList();
    private static final List<String> LOCATION_ROLES =
            Arrays.stream(LocationRole.values()).map(Enum::name).toList();
    private static final List<String> AVAILABILITY =
            Arrays.stream(VehicleAvailabilityStatus.values()).map(Enum::name).toList();
    private static final List<String> PRIORITIES =
            Arrays.stream(OrderPriority.values()).map(Enum::name).toList();

    private static final List<TargetField> LOCATION_FIELDS = List.of(
            TargetField.generatedCode("code", "The site's unique code (customer code, store code)."),
            TargetField.of("name", FieldKind.TEXT, true, 200, "The site's or customer's display name."),
            TargetField.choice("type", FieldKind.ENUM, true, LOCATION_TYPES, "What the place is."),
            TargetField.choice("roles", FieldKind.ENUM_LIST, true, LOCATION_ROLES,
                    "How the place is used: ORIGIN, DESTINATION or both."),
            TargetField.of("address", FieldKind.TEXT, false, 500, "Street line: street, number."),
            TargetField.of("addressReference", FieldKind.TEXT, false, 300, "A landmark or access note."),
            TargetField.of("district", FieldKind.TEXT, false, 120, "District / comuna / municipality."),
            TargetField.of("province", FieldKind.TEXT, false, 120, "Province / city."),
            TargetField.of("department", FieldKind.TEXT, false, 120, "Department / region / state."),
            TargetField.of("country", FieldKind.TEXT, false, 60, "Country code or name."),
            TargetField.of("latitude", FieldKind.LATITUDE, false, 0, "Latitude in decimal degrees."),
            TargetField.of("longitude", FieldKind.LONGITUDE, false, 0, "Longitude in decimal degrees."),
            TargetField.of("zoneCode", FieldKind.CODE, false, 32, "Code of an existing delivery zone."),
            TargetField.quantity("serviceTimeMinutes", FieldKind.INTEGER, QuantityUnit.MIN,
                    "Minutes spent at the site per delivery."),
            TargetField.of("windowStart", FieldKind.TIME, false, 0, "Usual receiving window start, HH:mm."),
            TargetField.of("windowEnd", FieldKind.TIME, false, 0, "Usual receiving window end, HH:mm."),
            TargetField.of("contactName", FieldKind.TEXT, false, 120, "Person who receives at the site."),
            TargetField.of("contactPhone", FieldKind.PHONE, false, 40, "Receiver's phone."),
            TargetField.of("contactEmail", FieldKind.EMAIL, false, 254, "Receiver's email."),
            TargetField.of("deliveryInstructions", FieldKind.TEXT, false, 500, "Notes for the driver."),
            TargetField.of("externalReference", FieldKind.TEXT, false, 100,
                    "The record's id in the system the file was exported from."));

    private static final List<TargetField> VEHICLE_FIELDS = List.of(
            TargetField.generatedCode("code", "The vehicle's internal code; the plate when absent."),
            TargetField.of("licensePlate", FieldKind.CODE, true, 12, "Licence plate (patente / placa)."),
            TargetField.of("vehicleTypeCode", FieldKind.CODE, true, 32, "Code of an existing vehicle type."),
            TargetField.of("carrierCode", FieldKind.CODE, false, 32, "Code of an existing carrier; blank = own fleet."),
            TargetField.quantity("maxWeightOverrideKg", FieldKind.DECIMAL, QuantityUnit.KG, "Weight capacity."),
            TargetField.quantity("maxVolumeOverrideM3", FieldKind.DECIMAL, QuantityUnit.M3, "Volume capacity."),
            TargetField.quantity("maxPalletsOverride", FieldKind.INTEGER, null, "Pallet positions."),
            TargetField.choice("availabilityStatus", FieldKind.ENUM, false, AVAILABILITY, "Availability."),
            new TargetField("externalReference", FieldKind.TEXT, false, 200, null, List.of(), false,
                    "The vehicle's id in the source system."));

    private static final List<TargetField> DRIVER_FIELDS = List.of(
            TargetField.generatedCode("code", "The driver's internal code; the document number when absent."),
            TargetField.of("firstName", FieldKind.TEXT, true, 100, "Given name(s)."),
            TargetField.of("lastName", FieldKind.TEXT, true, 100, "Surname(s)."),
            TargetField.of("documentType", FieldKind.TEXT, true, 32, "Identity document type (DNI, CE, RUT...)."),
            TargetField.of("documentNumber", FieldKind.CODE, true, 64, "Identity document number."),
            TargetField.of("phone", FieldKind.PHONE, false, 32, "Driver's phone."),
            TargetField.of("licenseNumber", FieldKind.CODE, true, 64, "Driving licence number (brevete)."),
            TargetField.of("licenseCategory", FieldKind.TEXT, false, 32, "Licence category / class."),
            TargetField.of("licenseExpiresOn", FieldKind.DATE, false, 0, "Licence expiry date."),
            TargetField.of("carrierCode", FieldKind.CODE, false, 32, "Code of an existing carrier."));

    private static final List<TargetField> ORDER_FIELDS = List.of(
            new TargetField("externalReference", FieldKind.CODE, true, 100, null, List.of(), true,
                    "Order / delivery number; rows sharing it are lines of one order."),
            TargetField.of("originCode", FieldKind.CODE, true, 32, "Code of the origin (warehouse / CD)."),
            TargetField.of("destinationCode", FieldKind.CODE, true, 32, "Code of the destination / customer site."),
            TargetField.of("customerName", FieldKind.TEXT, false, 200, "Customer name."),
            TargetField.of("customerReference", FieldKind.TEXT, false, 100, "Customer's PO number."),
            TargetField.of("serviceDate", FieldKind.DATE, true, 0, "Delivery date."),
            TargetField.choice("priority", FieldKind.ENUM, false, PRIORITIES, "Priority."),
            TargetField.of("windowStart", FieldKind.TIME, false, 0, "Delivery window start, HH:mm."),
            TargetField.of("windowEnd", FieldKind.TIME, false, 0, "Delivery window end, HH:mm."),
            TargetField.quantity("declaredWeightKg", FieldKind.DECIMAL, QuantityUnit.KG, "Total order weight."),
            TargetField.quantity("declaredVolumeM3", FieldKind.DECIMAL, QuantityUnit.M3, "Total order volume."),
            TargetField.quantity("declaredPallets", FieldKind.DECIMAL, null, "Total pallets."),
            TargetField.of("materialCode", FieldKind.CODE, false, 64, "Product / SKU code of the line."),
            TargetField.of("materialDescription", FieldKind.TEXT, false, 200, "Product description."),
            TargetField.quantity("quantity", FieldKind.DECIMAL, null, "Line quantity."),
            TargetField.of("uom", FieldKind.TEXT, false, 16, "Unit of measure of the line."),
            TargetField.quantity("unitWeightKg", FieldKind.DECIMAL, QuantityUnit.KG, "Weight per unit."),
            TargetField.quantity("unitVolumeM3", FieldKind.DECIMAL, QuantityUnit.M3, "Volume per unit."),
            TargetField.quantity("palletQuantity", FieldKind.DECIMAL, null, "Pallets of the line."));

    private static final Map<SmartImportTarget, List<TargetField>> FIELDS = Map.of(
            SmartImportTarget.LOCATIONS, LOCATION_FIELDS,
            SmartImportTarget.CUSTOMERS, LOCATION_FIELDS,
            SmartImportTarget.VEHICLES, VEHICLE_FIELDS,
            SmartImportTarget.DRIVERS, DRIVER_FIELDS,
            SmartImportTarget.ORDERS, ORDER_FIELDS);

    private SmartImportSchema() {
    }

    public static List<TargetField> fields(SmartImportTarget target) {
        return FIELDS.get(target);
    }

    public static Optional<TargetField> field(SmartImportTarget target, String key) {
        return fields(target).stream().filter(field -> field.key().equals(key)).findFirst();
    }

    public static Map<String, TargetField> byKey(SmartImportTarget target) {
        Map<String, TargetField> byKey = new LinkedHashMap<>();
        fields(target).forEach(field -> byKey.put(field.key(), field));
        return byKey;
    }

    /**
     * What a required field holds when the file has no column for it - offered as the mapping's
     * constant, which the person can change. Customers are delivery points; a plain location import
     * starts as a delivery point too, the most common thing a migrated file lists.
     */
    public static Map<String, String> defaults(SmartImportTarget target) {
        return switch (target) {
            case CUSTOMERS -> Map.of("type", LocationType.CUSTOMER.name(), "roles", LocationRole.DESTINATION.name());
            case LOCATIONS -> Map.of("type", LocationType.DELIVERY_POINT.name(),
                    "roles", LocationRole.DESTINATION.name());
            case VEHICLES -> Map.of("availabilityStatus", VehicleAvailabilityStatus.AVAILABLE.name());
            case DRIVERS -> Map.of("documentType", "DNI");
            case ORDERS -> Map.of("priority", OrderPriority.NORMAL.name());
        };
    }
}
