package com.ebim.tms.intelligence.application.smartimport;

import com.ebim.tms.intelligence.application.smartimport.DrivinRoutesPreset.Field;
import com.ebim.tms.shared.api.InvalidRequestException;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Reads a Drivin route export (one row per stop) into routes and stops, on the smart importer's grid
 * reader ({@link SmartImportService#read}) and cell normalisers ({@link CellValues}), with the
 * {@link DrivinRoutesPreset} mapping or the person's own. Pure: no database, no network.
 *
 * <p>A row with sequence {@code 0} is the depot, not a stop, when it has coordinates. A stop without
 * coordinates is kept with null coordinates - the caller geocodes it or leaves it out of both plans.
 */
public final class DrivinRouteFileReader {

    private DrivinRouteFileReader() {
    }

    /** One stop row. Coordinates are null when the file has none. */
    public record StopRow(int rowNumber, String routeId, String vehicle, int sequence, String customerCode,
            String customerName, String address, String district, BigDecimal latitude, BigDecimal longitude,
            LocalTime windowStart, LocalTime windowEnd, int serviceMinutes, BigDecimal weightKg,
            BigDecimal volumeM3) {

        public String key() {
            return "R" + rowNumber;
        }
    }

    /** What the file says about one route as a whole (the first non-blank value of each column). */
    public record RouteInfo(String routeId, String vehicle, BigDecimal reportedKm, BigDecimal capacityKg,
            BigDecimal capacityM3) {
    }

    /**
     * @param mapping  field -> column label actually used
     * @param routes   in order of first appearance
     * @param stops    every stop row, sorted by route (first appearance) and sequence
     * @param warnings for the person, in Spanish
     */
    public record DrivinRouteFile(List<String> headers, Map<Field, String> mapping, int rowsRead,
            Map<String, RouteInfo> routes, List<StopRow> stops, BigDecimal depotLatitude, BigDecimal depotLongitude,
            List<String> warnings) {
    }

    public static DrivinRouteFile read(byte[] content, String fileName, Map<Field, String> overrides) {
        SourceGrid grid = SmartImportService.read(content, fileName);
        Map<Field, String> mapping = new EnumMap<>(Field.class);
        mapping.putAll(DrivinRoutesPreset.propose(grid.headers()));
        if (overrides != null) {
            overrides.forEach((field, column) -> {
                if (column == null || column.isBlank()) {
                    mapping.remove(field);
                } else if (grid.indexOf(column) < 0) {
                    throw new InvalidRequestException("The file has no column \"" + column + "\".");
                } else {
                    mapping.put(field, column);
                }
            });
        }
        return parse(grid, mapping);
    }

    static DrivinRouteFile parse(SourceGrid grid, Map<Field, String> mapping) {
        if (!mapping.containsKey(Field.ROUTE) && !mapping.containsKey(Field.VEHICLE)) {
            throw new InvalidRequestException("No column of the file was recognised as the route or the vehicle"
                    + " (\"Ruta\", \"Vehículo\", \"Patente\"...).");
        }
        boolean hasCoordinates = mapping.containsKey(Field.COORDINATES)
                || mapping.containsKey(Field.LATITUDE) && mapping.containsKey(Field.LONGITUDE);
        if (!hasCoordinates && !mapping.containsKey(Field.ADDRESS)) {
            throw new InvalidRequestException("No column of the file was recognised as coordinates or an address.");
        }
        List<String> warnings = new ArrayList<>();
        Map<String, RouteInfo> routes = new LinkedHashMap<>();
        Map<String, List<StopRow>> stopsByRoute = new LinkedHashMap<>();
        BigDecimal depotLat = null;
        BigDecimal depotLon = null;
        int noRoute = 0;
        boolean capacityTonnes = mapping.containsKey(Field.CAPACITY_KG)
                && DrivinRoutesPreset.inTonnes(mapping.get(Field.CAPACITY_KG));
        boolean weightTonnes = mapping.containsKey(Field.WEIGHT_KG)
                && DrivinRoutesPreset.inTonnes(mapping.get(Field.WEIGHT_KG));

        for (SourceGrid.Row row : grid.rows()) {
            String route = text(grid, row, mapping, Field.ROUTE);
            String vehicle = text(grid, row, mapping, Field.VEHICLE);
            String routeId = route != null ? route : vehicle;
            if (routeId == null) {
                noRoute++;
                continue;
            }
            BigDecimal[] point = point(grid, row, mapping);
            if (depotLat == null) {
                BigDecimal lat = number(grid, row, mapping, Field.DEPOT_LATITUDE);
                BigDecimal lon = number(grid, row, mapping, Field.DEPOT_LONGITUDE);
                if (validLat(lat) && validLon(lon)) {
                    depotLat = lat;
                    depotLon = lon;
                }
            }
            BigDecimal reportedKm = number(grid, row, mapping, Field.ROUTE_KM);
            BigDecimal capacityKg = scaled(number(grid, row, mapping, Field.CAPACITY_KG), capacityTonnes);
            BigDecimal capacityM3 = number(grid, row, mapping, Field.CAPACITY_M3);
            RouteInfo known = routes.get(routeId);
            routes.put(routeId, known == null
                    ? new RouteInfo(routeId, vehicle, reportedKm, capacityKg, capacityM3)
                    : new RouteInfo(routeId, first(known.vehicle(), vehicle), first(known.reportedKm(), reportedKm),
                            first(known.capacityKg(), capacityKg), first(known.capacityM3(), capacityM3)));
            BigDecimal sequenceValue = number(grid, row, mapping, Field.SEQUENCE);
            int sequence = sequenceValue == null ? Integer.MAX_VALUE : sequenceValue.intValue();
            if (sequence == 0) {
                if (point != null && depotLat == null) {
                    depotLat = point[0];
                    depotLon = point[1];
                }
                continue;
            }


            LocalTime start = time(text(grid, row, mapping, Field.WINDOW_START));
            LocalTime end = time(text(grid, row, mapping, Field.WINDOW_END));
            String window = text(grid, row, mapping, Field.WINDOW);
            if (start == null && end == null && window != null) {
                Optional<String[]> range = CellValues.timeRange(window);
                if (range.isPresent()) {
                    start = LocalTime.parse(range.get()[0]);
                    end = LocalTime.parse(range.get()[1]);
                }
            }
            String customerName = text(grid, row, mapping, Field.CUSTOMER_NAME);
            String customerCode = text(grid, row, mapping, Field.CUSTOMER_CODE);
            StopRow stop = new StopRow(row.rowNumber(), routeId, vehicle, sequence, customerCode,
                    customerName != null ? customerName : customerCode != null ? customerCode : "Fila " + row.rowNumber(),
                    text(grid, row, mapping, Field.ADDRESS), text(grid, row, mapping, Field.DISTRICT),
                    point == null ? null : point[0], point == null ? null : point[1], start, end,
                    minutes(text(grid, row, mapping, Field.SERVICE_MINUTES)),
                    scaled(number(grid, row, mapping, Field.WEIGHT_KG), weightTonnes),
                    number(grid, row, mapping, Field.VOLUME_M3));
            stopsByRoute.computeIfAbsent(routeId, key -> new ArrayList<>()).add(stop);
        }
        if (noRoute > 0) {
            warnings.add(noRoute + " fila(s) sin ruta ni vehículo se ignoraron.");
        }
        List<StopRow> stops = new ArrayList<>();
        stopsByRoute.values().forEach(list -> {
            List<StopRow> sorted = new ArrayList<>(list);
            sorted.sort((a, b) -> Integer.compare(a.sequence(), b.sequence()));
            stops.addAll(sorted);
        });
        if (!mapping.containsKey(Field.SEQUENCE)) {
            warnings.add("El archivo no trae la secuencia de visita: se usa el orden de las filas.");
        }
        return new DrivinRouteFile(grid.headers(), Map.copyOf(mapping), grid.rows().size(), routes, stops, depotLat,
                depotLon, warnings);
    }

    // --- cells ------------------------------------------------------------------------------------

    private static String text(SourceGrid grid, SourceGrid.Row row, Map<Field, String> mapping, Field field) {
        String column = mapping.get(field);
        if (column == null) {
            return null;
        }
        String value = row.cell(grid.indexOf(column));
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static BigDecimal number(SourceGrid grid, SourceGrid.Row row, Map<Field, String> mapping, Field field) {
        return CellValues.number(text(grid, row, mapping, field)).map(CellValues.ParsedNumber::value).orElse(null);
    }

    private static BigDecimal[] point(SourceGrid grid, SourceGrid.Row row, Map<Field, String> mapping) {
        BigDecimal lat = number(grid, row, mapping, Field.LATITUDE);
        BigDecimal lon = number(grid, row, mapping, Field.LONGITUDE);
        if ((lat == null || lon == null) && mapping.containsKey(Field.COORDINATES)) {
            Optional<String[]> both = CellValues.latLng(text(grid, row, mapping, Field.COORDINATES));
            if (both.isPresent()) {
                lat = new BigDecimal(both.get()[0]);
                lon = new BigDecimal(both.get()[1]);
            }
        }
        if (!validLat(lat) || !validLon(lon) || lat.signum() == 0 && lon.signum() == 0) {
            return null;
        }
        return new BigDecimal[] {lat, lon};
    }

    static LocalTime time(String raw) {
        return CellValues.time(raw).map(LocalTime::parse).orElse(null);
    }

    /** "15", "15 min", "00:15" or "0:15:00" as minutes; 0 when blank or unreadable. */
    static int minutes(String raw) {
        if (raw == null) {
            return 0;
        }
        if (raw.contains(":")) {
            String[] parts = raw.strip().split(":");
            try {
                return Integer.parseInt(parts[0].strip()) * 60 + Integer.parseInt(parts[1].strip());
            } catch (NumberFormatException unreadable) {
                return 0;
            }
        }
        return CellValues.number(raw).map(parsed -> Math.max(0, parsed.value().intValue())).orElse(0);
    }

    private static BigDecimal scaled(BigDecimal value, boolean tonnes) {
        return value == null || !tonnes ? value : value.multiply(BigDecimal.valueOf(1000));
    }

    private static boolean validLat(BigDecimal value) {
        return value != null && value.abs().compareTo(BigDecimal.valueOf(90)) <= 0;
    }

    private static boolean validLon(BigDecimal value) {
        return value != null && value.abs().compareTo(BigDecimal.valueOf(180)) <= 0;
    }

    private static <T> T first(T known, T candidate) {
        return known != null ? known : candidate;
    }
}
