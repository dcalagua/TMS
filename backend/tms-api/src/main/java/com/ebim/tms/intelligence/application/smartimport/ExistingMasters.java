package com.ebim.tms.intelligence.application.smartimport;

import com.ebim.tms.fleet.application.CarrierFilter;
import com.ebim.tms.fleet.application.CarrierService;
import com.ebim.tms.fleet.application.DriverFilter;
import com.ebim.tms.fleet.application.DriverService;
import com.ebim.tms.fleet.application.DriverView;
import com.ebim.tms.fleet.application.VehicleFilter;
import com.ebim.tms.fleet.application.VehicleService;
import com.ebim.tms.fleet.application.VehicleTypeFilter;
import com.ebim.tms.fleet.application.VehicleTypeService;
import com.ebim.tms.fleet.application.VehicleView;
import com.ebim.tms.masterdata.application.LocationFilter;
import com.ebim.tms.masterdata.application.LocationService;
import com.ebim.tms.masterdata.application.LocationView;
import com.ebim.tms.masterdata.application.ZoneFilter;
import com.ebim.tms.masterdata.application.ZoneService;
import com.ebim.tms.shared.api.PageQuery;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.security.CompanyScope;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import org.springframework.stereotype.Component;

/**
 * The company's existing masters, read once per preview (and per commit batch) through the owning
 * modules' own application services - the same reads their list screens make, so tenant predicates
 * and RLS apply exactly as there (ADR-035 §5: {@code intelligence} never touches a module's
 * persistence). Only what duplicate detection and code resolution need is kept.
 */
@Component
public class ExistingMasters {

    /** Beyond this many records a duplicate check by name is skipped and the preview says so. */
    static final int MAX_RECORDS = 25_000;
    private static final int PAGE = PageQuery.MAX_SIZE;

    private final LocationService locations;
    private final ZoneService zones;
    private final VehicleService vehicles;
    private final VehicleTypeService vehicleTypes;
    private final CarrierService carriers;
    private final DriverService drivers;

    public ExistingMasters(LocationService locations, ZoneService zones, VehicleService vehicles,
            VehicleTypeService vehicleTypes, CarrierService carriers, DriverService drivers) {
        this.locations = locations;
        this.zones = zones;
        this.vehicles = vehicles;
        this.vehicleTypes = vehicleTypes;
        this.carriers = carriers;
        this.drivers = drivers;
    }

    /** A master as duplicate detection sees it. */
    public record Entry(String code, String name, String secondaryKey) {
    }

    /**
     * @param byCode       existing records by upper-case code
     * @param bySecondary  existing records by their second identity: normalised name + address for a
     *                     location, plate for a vehicle, document number for a driver
     * @param zoneIds      zone ids by upper-case code (locations)
     * @param vehicleTypeIds vehicle type ids by upper-case code (vehicles)
     * @param carrierIds   carrier ids by upper-case code (vehicles, drivers)
     * @param complete     false when the company has more than {@link #MAX_RECORDS} records and the
     *                     check by second identity only saw the first ones
     */
    public record Snapshot(Map<String, Entry> byCode, Map<String, Entry> bySecondary, Map<String, UUID> zoneIds,
            Map<String, UUID> vehicleTypeIds, Map<String, UUID> carrierIds, boolean complete) {

        public static Snapshot empty() {
            return new Snapshot(Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), true);
        }
    }

    public Snapshot snapshot(CompanyScope scope, SmartImportTarget target) {
        Map<String, Entry> byCode = new HashMap<>();
        Map<String, Entry> bySecondary = new HashMap<>();
        Map<String, UUID> zoneIds = new HashMap<>();
        Map<String, UUID> typeIds = new HashMap<>();
        Map<String, UUID> carrierIds = new HashMap<>();
        boolean complete = true;
        switch (target) {
            case LOCATIONS, CUSTOMERS -> {
                complete = readAll(page -> locations.list(scope, new LocationFilter(null, null, null, null, null), page),
                        (LocationView view) -> {
                            Entry entry = new Entry(view.code(), view.name(), nameAddressKey(view.name(), view.address()));
                            byCode.put(upper(view.code()), entry);
                            bySecondary.putIfAbsent(entry.secondaryKey(), entry);
                        });
                readAll(page -> zones.list(scope, new ZoneFilter(null, null, null), page),
                        view -> zoneIds.put(upper(view.code()), view.id()));
            }
            case VEHICLES -> {
                complete = readAll(page -> vehicles.list(scope, new VehicleFilter(null, null, null, null, null, null),
                        page), (VehicleView view) -> {
                            Entry entry = new Entry(view.code(), view.licensePlate(), plateKey(view.licensePlate()));
                            byCode.put(upper(view.code()), entry);
                            bySecondary.putIfAbsent(entry.secondaryKey(), entry);
                        });
                readAll(page -> vehicleTypes.list(scope, new VehicleTypeFilter(null, null, null, null), page),
                        view -> typeIds.put(upper(view.code()), view.id()));
                readAll(page -> carriers.list(scope, new CarrierFilter(null, null, null, null), page),
                        view -> carrierIds.put(upper(view.code()), view.id()));
            }
            case DRIVERS -> {
                complete = readAll(page -> drivers.list(scope, new DriverFilter(null, null, null, null, null), page),
                        (DriverView view) -> {
                            Entry entry = new Entry(view.code(), view.fullName(), documentKey(view.documentNumber()));
                            byCode.put(upper(view.code()), entry);
                            bySecondary.putIfAbsent(entry.secondaryKey(), entry);
                        });
                readAll(page -> carriers.list(scope, new CarrierFilter(null, null, null, null), page),
                        view -> carrierIds.put(upper(view.code()), view.id()));
            }
            case ORDERS -> {
                // Orders are checked by the order import itself (external source + reference).
            }
        }
        return new Snapshot(byCode, bySecondary, zoneIds, typeIds, carrierIds, complete);
    }

    /** "Av. Javier Prado Este 4200" + "Tottus Javier Prado" -> one comparable key. */
    public static String nameAddressKey(String name, String address) {
        return CellValues.fold(name) + "|" + addressKey(address);
    }

    static String addressKey(String address) {
        String folded = " " + CellValues.fold(address) + " ";
        folded = folded.replace(" avenida ", " av ").replace(" jiron ", " jr ").replace(" calle ", " ca ")
                .replace(" pasaje ", " psje ").replace(" numero ", " ").replace(" nro ", " ").replace(" n ", " ");
        return folded.strip().replaceAll("\\s+", " ");
    }

    public static String plateKey(String plate) {
        return plate == null ? "" : plate.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    public static String documentKey(String document) {
        return document == null ? "" : document.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    static String upper(String code) {
        return code == null ? "" : code.strip().toUpperCase(Locale.ROOT);
    }

    /** Pages through a list endpoint; false when it stopped at {@link #MAX_RECORDS}. */
    private static <T> boolean readAll(Function<PageQuery, PageResponse<T>> list, Consumer<T> each) {
        int read = 0;
        for (int page = 0; ; page++) {
            PageResponse<T> response = list.apply(new PageQuery(page, PAGE, null));
            List<T> content = response.content();
            content.forEach(each);
            read += content.size();
            if (content.size() < PAGE || read >= response.totalElements()) {
                return true;
            }
            if (read >= MAX_RECORDS) {
                return false;
            }
        }
    }
}
