package com.ebim.tms.planning.application;

import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.OrderAmounts;
import com.ebim.tms.shared.reference.PlannableOrder;
import com.ebim.tms.shared.reference.RouteTemplate;
import com.ebim.tms.shared.reference.VehicleCapacityReference;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * A seeded, realistic distribution day over metropolitan Lima - the fixture the scale benchmark
 * (ADR-034 addendum) and the fleet simulator tests share.
 *
 * <p>Two warehouses, Lurin (south) and Callao (west), as a prospect with two distribution centres
 * has. One order per stop, spread over the metropolitan box; a third of them with a requested
 * window (morning or afternoon); weights between 30 and 450 kg; a fleet mixing 4, 6 and 8 tonne
 * trucks; eight corridors fanning out of the run's origin by bearing, so {@code HEURISTIC_V1} gets
 * the master routes a real company has rather than one undifferentiated pile.
 *
 * <p>Deterministic: the same size and seed give the same day, byte for byte.
 */
final class SyntheticPlanningDay {

    static final LocalDate DATE = LocalDate.of(2026, 12, 1);
    static final UUID LURIN = id("depot-lurin");
    static final UUID CALLAO = id("depot-callao");
    static final GeoPoint LURIN_POINT = point(-12.2600, -76.8900);
    static final GeoPoint CALLAO_POINT = point(-12.0508, -77.1181);
    static final int SERVICE_MINUTES = 12;

    private static final LocalTime[][] WINDOWS = {
        {LocalTime.of(8, 0), LocalTime.of(12, 0)},
        {LocalTime.of(9, 0), LocalTime.of(13, 0)},
        {LocalTime.of(13, 0), LocalTime.of(17, 0)},
        {LocalTime.of(14, 0), LocalTime.of(18, 0)},
    };

    final UUID originId;
    final List<PlannableOrder> orders = new ArrayList<>();
    final List<VehicleCapacityReference> vehicles = new ArrayList<>();
    final List<RouteTemplate> routes = new ArrayList<>();
    /** Every place of the day with its coordinates: both depots and every stop. */
    final Map<UUID, MasterReference> places = new LinkedHashMap<>();
    final Map<UUID, Integer> serviceMinutes = new LinkedHashMap<>();

    private SyntheticPlanningDay(UUID originId) {
        this.originId = originId;
    }

    static SyntheticPlanningDay of(int stops, int vehicleCount, long seed) {
        SyntheticPlanningDay day = new SyntheticPlanningDay(LURIN);
        Random random = new Random(seed);
        day.places.put(LURIN, place(LURIN, "CD-LURIN", LURIN_POINT));
        day.places.put(CALLAO, place(CALLAO, "CD-CALLAO", CALLAO_POINT));

        List<UUID> destinations = new ArrayList<>();
        for (int index = 0; index < stops; index++) {
            UUID destination = id("stop-" + seed + "-" + index);
            double lat = -12.28 + random.nextDouble() * 0.38;   // -12.28 .. -11.90
            double lon = -77.12 + random.nextDouble() * 0.22;   // -77.12 .. -76.90
            day.places.put(destination, place(destination, String.format("ST-%04d", index), point(lat, lon)));
            day.serviceMinutes.put(destination, SERVICE_MINUTES);
            destinations.add(destination);

            LocalTime start = null;
            LocalTime end = null;
            if (random.nextDouble() < 0.33) {
                LocalTime[] window = WINDOWS[random.nextInt(WINDOWS.length)];
                start = window[0];
                end = window[1];
            }
            double weight = 30 + random.nextDouble() * 420;
            day.orders.add(new PlannableOrder(id("order-" + seed + "-" + index), String.format("TO-%05d", index),
                    LURIN, destination, "Cliente " + index, null, DATE, "NORMAL", start, end,
                    scaled(weight, 1), scaled(weight / 250, 3), scaled(weight / 500, 2), null, null,
                    OrderAmounts.NONE));
        }

        double[][] types = {{4000, 20, 10}, {6000, 30, 14}, {8000, 40, 18}};
        for (int index = 0; index < vehicleCount; index++) {
            double[] type = types[index % types.length];
            String code = String.format("TRK-%03d", index);
            day.vehicles.add(new VehicleCapacityReference(id("vehicle-" + code), code, "PLT-" + index, null, null,
                    id("type-" + (int) type[0]), "T" + (int) (type[0] / 1000), BigDecimal.valueOf(type[0]),
                    BigDecimal.valueOf(type[1]), (int) type[2], true, "AVAILABLE"));
        }
        // Heaviest first, as VehicleLookupPort returns them.
        day.vehicles.sort(Comparator.comparing(VehicleCapacityReference::maxWeightKg).reversed()
                .thenComparing(VehicleCapacityReference::code));

        // Eight corridors by bearing from the origin, stops in distance order along each.
        GeoPoint origin = LURIN_POINT;
        Map<Integer, List<UUID>> sectors = new LinkedHashMap<>();
        for (UUID destination : destinations) {
            GeoPoint at = day.pointOf(destination);
            double bearing = Math.atan2(at.latitudeDegrees() - origin.latitudeDegrees(),
                    at.longitudeDegrees() - origin.longitudeDegrees());
            int sector = (int) Math.floor((bearing + Math.PI) / (2 * Math.PI) * 8) % 8;
            sectors.computeIfAbsent(sector, ignored -> new ArrayList<>()).add(destination);
        }
        sectors.forEach((sector, members) -> {
            members.sort(Comparator.comparing(member -> origin.greatCircleKmTo(day.pointOf(member))));
            day.routes.add(new RouteTemplate(id("route-" + seed + "-" + sector), String.format("R-%02d", sector),
                    "Corredor " + sector, LURIN, members, true));
        });
        day.routes.sort(Comparator.comparing(RouteTemplate::code));
        return day;
    }

    GeoPoint pointOf(UUID placeId) {
        MasterReference place = places.get(placeId);
        return GeoPoint.of(place.latitude(), place.longitude());
    }

    /** Every place id of the day in the order a planning run resolves them: origin first, then stops. */
    List<UUID> placeIds() {
        List<UUID> ids = new ArrayList<>();
        ids.add(originId);
        orders.forEach(order -> ids.add(order.destinationId()));
        return ids;
    }

    PlanningInput input(TravelMatrix travel) {
        return new PlanningInput(originId, DATE, orders, vehicles, routes, travel, serviceMinutes,
                PlanningShift.DEFAULT, Map.of());
    }

    static UUID id(String label) {
        return UUID.nameUUIDFromBytes(label.getBytes(StandardCharsets.UTF_8));
    }

    private static GeoPoint point(double lat, double lon) {
        return new GeoPoint(BigDecimal.valueOf(lat).setScale(6, RoundingMode.HALF_UP),
                BigDecimal.valueOf(lon).setScale(6, RoundingMode.HALF_UP));
    }

    private static MasterReference place(UUID id, String code, GeoPoint point) {
        return new MasterReference(id, code, code, point.latitude(), point.longitude(), null);
    }

    private static BigDecimal scaled(double value, int scale) {
        return BigDecimal.valueOf(value).setScale(scale, RoundingMode.HALF_UP);
    }
}
