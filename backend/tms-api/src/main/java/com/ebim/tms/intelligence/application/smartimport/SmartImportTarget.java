package com.ebim.tms.intelligence.application.smartimport;

import com.ebim.tms.shared.security.Permission;

/**
 * What a smart import creates. Each target writes through the owning module's own service and is
 * gated by that master's existing manage permission - importing three hundred drivers must not be
 * an easier authorisation than creating one by hand (ADR-035 addendum, smart importer).
 */
public enum SmartImportTarget {

    /** Any location (warehouse, store, delivery point...), through {@code LocationService.create}. */
    LOCATIONS(Permission.MASTERDATA_LOCATION_MANAGE),

    /**
     * A customer's delivery points: locations of type {@code CUSTOMER} with the {@code DESTINATION}
     * role by default. What a routing tool calls "clientes" is, in TMS, a place goods are delivered to.
     */
    CUSTOMERS(Permission.MASTERDATA_LOCATION_MANAGE),

    /** Vehicles, through {@code VehicleService.create}. */
    VEHICLES(Permission.FLEET_VEHICLE_MANAGE),

    /** Drivers, through {@code DriverService.create}. */
    DRIVERS(Permission.FLEET_DRIVER_MANAGE),

    /** Transport orders, through the bulk order import ({@code OrderImportService}). */
    ORDERS(Permission.ORDERS_ORDER_MANAGE);

    private final Permission managePermission;

    SmartImportTarget(Permission managePermission) {
        this.managePermission = managePermission;
    }

    public Permission managePermission() {
        return managePermission;
    }

    public boolean isLocation() {
        return this == LOCATIONS || this == CUSTOMERS;
    }
}
