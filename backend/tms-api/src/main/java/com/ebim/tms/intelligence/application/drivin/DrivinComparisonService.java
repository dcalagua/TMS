package com.ebim.tms.intelligence.application.drivin;

import com.ebim.tms.intelligence.application.drivin.DrivinComparisonView.DepotSource;
import com.ebim.tms.intelligence.application.drivin.DrivinComparisonView.DistanceMode;
import com.ebim.tms.intelligence.application.drivin.DrivinComparisonView.ExcludedStop;
import com.ebim.tms.intelligence.application.drivin.DrivinComparisonView.MappingLine;
import com.ebim.tms.intelligence.application.drivin.DrivinComparisonView.RouteView;
import com.ebim.tms.intelligence.application.drivin.DrivinComparisonView.Savings;
import com.ebim.tms.intelligence.application.drivin.DrivinComparisonView.SideView;
import com.ebim.tms.intelligence.application.smartimport.DrivinRouteFileReader;
import com.ebim.tms.intelligence.application.smartimport.DrivinRouteFileReader.DrivinRouteFile;
import com.ebim.tms.intelligence.application.smartimport.DrivinRouteFileReader.RouteInfo;
import com.ebim.tms.intelligence.application.smartimport.DrivinRouteFileReader.StopRow;
import com.ebim.tms.intelligence.application.smartimport.DrivinRoutesPreset.Field;
import com.ebim.tms.planning.application.RouteComparisonProblem;
import com.ebim.tms.planning.application.RouteComparisonResult;
import com.ebim.tms.planning.application.RouteComparisonSimulator;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.geocoding.GeocodeCandidate;
import com.ebim.tms.shared.geocoding.GeocodeQuery;
import com.ebim.tms.shared.geocoding.GeocodeResult;
import com.ebim.tms.shared.geocoding.GeocodingPort;
import com.ebim.tms.shared.security.CompanyScope;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * «Comparador Drivin vs EBIM»: reads a Drivin route export, measures Drivin's routes exactly as given
 * and plans the same stops with the same vehicles through {@link RouteComparisonSimulator} - one ruler,
 * nothing stored, no order or trip created.
 *
 * <p>Stops without coordinates are geocoded through {@link GeocodingPort} when one is configured (at
 * most {@value #MAX_GEOCODES} per file); the rest are listed as «sin coordenadas» and left out of both
 * plans equally.
 */
@Service
public class DrivinComparisonService {

    private static final Logger log = LoggerFactory.getLogger(DrivinComparisonService.class);

    static final int MAX_GEOCODES = 25;
    static final BigDecimal DEFAULT_CO2_KG_PER_KM = new BigDecimal("0.85");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal SIXTY = BigDecimal.valueOf(60);

    private final RouteComparisonSimulator simulator;
    private final GeocodingPort geocoding;

    public DrivinComparisonService(RouteComparisonSimulator simulator, GeocodingPort geocoding) {
        this.simulator = simulator;
        this.geocoding = geocoding;
    }

    /** The options of one comparison; every field may be null. */
    public record Options(BigDecimal costPerKm, BigDecimal co2KgPerKm, BigDecimal depotLatitude,
            BigDecimal depotLongitude, Map<Field, String> mapping) {
    }

    public DrivinComparisonView compare(CompanyScope scope, byte[] content, String fileName, Options options) {
        DrivinRouteFile file = DrivinRouteFileReader.read(content, fileName, options.mapping());
        if (file.stops().size() > RouteComparisonSimulator.MAX_STOPS) {
            throw new InvalidRequestException("The comparison accepts at most " + RouteComparisonSimulator.MAX_STOPS
                    + " stops; the file has " + file.stops().size() + ".");
        }
        List<String> warnings = new ArrayList<>(file.warnings());

        // Coordinates: the file's, else the geocoder's, else out of both plans.
        Map<String, BigDecimal[]> located = new HashMap<>();
        List<ExcludedStop> excluded = new ArrayList<>();
        int geocoded = 0;
        int geocodeAttempts = 0;
        for (StopRow stop : file.stops()) {
            if (stop.latitude() != null) {
                located.put(stop.key(), new BigDecimal[] {stop.latitude(), stop.longitude()});
                continue;
            }
            BigDecimal[] found = null;
            if (stop.address() != null && geocodeAttempts < MAX_GEOCODES && geocoding.isAvailable()) {
                geocodeAttempts++;
                found = geocode(stop);
            }
            if (found != null) {
                located.put(stop.key(), found);
                geocoded++;
            } else {
                excluded.add(new ExcludedStop(stop.rowNumber(), stop.routeId(), stop.customerName(), stop.address()));
            }
        }
        if (!excluded.isEmpty()) {
            warnings.add(excluded.size() + " parada(s) sin coordenadas quedaron fuera de ambos planes por igual.");
        }

        // The depot: the request's, the file's, else the centre of the stops.
        BigDecimal depotLat = options.depotLatitude();
        BigDecimal depotLon = options.depotLongitude();
        DepotSource depotSource = DepotSource.REQUEST;
        if (depotLat == null || depotLon == null) {
            depotLat = file.depotLatitude();
            depotLon = file.depotLongitude();
            depotSource = DepotSource.FILE;
        }
        if (depotLat == null || depotLon == null) {
            BigDecimal[] centre = centroid(located.values());
            if (centre == null) {
                throw new InvalidRequestException("No stop of the file has coordinates; there is nothing to compare.");
            }
            depotLat = centre[0];
            depotLon = centre[1];
            depotSource = DepotSource.CENTROID;
            warnings.add("El archivo no indica el depósito: ambos planes parten del centro geográfico de las paradas.");
        }

        List<RouteComparisonProblem.Stop> stops = new ArrayList<>();
        Map<String, List<String>> keysByRoute = new LinkedHashMap<>();
        Map<String, String> nameByKey = new HashMap<>();
        for (StopRow stop : file.stops()) {
            BigDecimal[] point = located.get(stop.key());
            if (point == null) {
                continue;
            }
            stops.add(new RouteComparisonProblem.Stop(stop.key(), stop.customerCode(), stop.customerName(),
                    stop.address(), point[0], point[1], stop.windowStart(), stop.windowEnd(), stop.serviceMinutes(),
                    stop.weightKg(), stop.volumeM3()));
            keysByRoute.computeIfAbsent(stop.routeId(), key -> new ArrayList<>()).add(stop.key());
            nameByKey.put(stop.key(), stop.customerName());
        }
        List<RouteComparisonProblem.BaselineRoute> routes = new ArrayList<>();
        keysByRoute.forEach((routeId, keys) -> {
            RouteInfo info = file.routes().get(routeId);
            routes.add(new RouteComparisonProblem.BaselineRoute(routeId, info == null ? null : info.vehicle(), keys,
                    info == null ? null : info.reportedKm(), info == null ? null : info.capacityKg(),
                    info == null ? null : info.capacityM3()));
        });

        RouteComparisonResult result = simulator.compare(scope.companyId(),
                new RouteComparisonProblem(depotLat, depotLon, stops, routes));
        if (result.ebim().unplannedStops() > 0) {
            warnings.add(result.ebim().unplannedStops() + " parada(s) no cupieron en el plan EBIM con la misma flota"
                    + " y turno; revise capacidades.");
        }

        BigDecimal costPerKm = positiveOrNull(options.costPerKm());
        BigDecimal co2 = positiveOrNull(options.co2KgPerKm()) == null ? DEFAULT_CO2_KG_PER_KM : options.co2KgPerKm();
        SideView drivin = side(result.baseline(), costPerKm, co2, nameByKey);
        SideView ebim = side(result.ebim(), costPerKm, co2, nameByKey);

        List<MappingLine> mapping = new ArrayList<>();
        for (Field field : Field.values()) {
            String column = file.mapping().get(field);
            if (column != null) {
                mapping.add(new MappingLine(field, column));
            }
        }
        return new DrivinComparisonView(fileName, file.rowsRead(), mapping, file.headers(), warnings, excluded,
                geocoded, depotLat, depotLon, depotSource,
                result.distanceEstimated() ? DistanceMode.ESTIMATED : DistanceMode.ROAD,
                result.capacitySource(), result.engine(), result.optimisationMillis(), costPerKm, co2, drivin, ebim,
                savings(drivin, ebim));
    }

    private BigDecimal[] geocode(StopRow stop) {
        try {
            GeocodeResult result = geocoding.geocode(
                    new GeocodeQuery(stop.address(), stop.district(), null, null, null), 1);
            if (result.status() == GeocodeResult.Status.FOUND && !result.candidates().isEmpty()) {
                GeocodeCandidate best = result.candidates().get(0);
                if (best.latitude() != null && best.longitude() != null) {
                    return new BigDecimal[] {best.latitude(), best.longitude()};
                }
            }
        } catch (RuntimeException failed) {
            log.warn("drivin comparison: geocoding row {} failed: {}", stop.rowNumber(), failed.toString());
        }
        return null;
    }

    // --- the comparison math (package-private for the tests) ---------------------------------------

    static SideView side(RouteComparisonResult.Side side, BigDecimal costPerKm, BigDecimal co2KgPerKm,
            Map<String, String> nameByKey) {
        List<RouteView> routes = new ArrayList<>();
        for (RouteComparisonResult.Route route : side.routes()) {
            List<String> names = route.stopKeys().stream().map(key -> nameByKey.getOrDefault(key, key)).toList();
            routes.add(new RouteView(route.routeId(), route.vehicleLabel(), route.stops(), route.km(),
                    route.minutes(), route.lateStops(), route.loadKg(), route.utilisationPercent(), route.reportedKm(),
                    money(route.km(), costPerKm), names, route.path()));
        }
        BigDecimal hours = BigDecimal.valueOf(side.totalMinutes()).divide(SIXTY, 1, RoundingMode.HALF_UP);
        BigDecimal co2 = side.totalKm().multiply(co2KgPerKm).setScale(0, RoundingMode.HALF_UP);
        return new SideView(side.vehiclesUsed(), side.stops(), side.unplannedStops(), side.totalKm(), hours,
                side.totalMinutes(), side.lateStops(), side.averageUtilisationPercent(),
                money(side.totalKm(), costPerKm), co2, side.reportedKm(), routes);
    }

    static Savings savings(SideView drivin, SideView ebim) {
        BigDecimal km = drivin.km().subtract(ebim.km());
        BigDecimal hours = drivin.hours().subtract(ebim.hours());
        BigDecimal cost = drivin.cost() == null || ebim.cost() == null ? null : drivin.cost().subtract(ebim.cost());
        return new Savings(percent(km, drivin.km()), km, percent(hours, drivin.hours()), hours,
                drivin.vehiclesUsed() - ebim.vehiclesUsed(), drivin.lateStops() - ebim.lateStops(), cost,
                cost == null ? null : percent(cost, drivin.cost()),
                drivin.co2Kg().subtract(ebim.co2Kg()));
    }

    static BigDecimal percent(BigDecimal saved, BigDecimal base) {
        if (base == null || base.signum() == 0) {
            return BigDecimal.ZERO.setScale(1);
        }
        return saved.multiply(HUNDRED).divide(base, 1, RoundingMode.HALF_UP);
    }

    private static BigDecimal money(BigDecimal km, BigDecimal costPerKm) {
        return costPerKm == null ? null : km.multiply(costPerKm).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal positiveOrNull(BigDecimal value) {
        return value == null || value.signum() <= 0 ? null : value;
    }

    private static BigDecimal[] centroid(Iterable<BigDecimal[]> points) {
        BigDecimal lat = BigDecimal.ZERO;
        BigDecimal lon = BigDecimal.ZERO;
        int count = 0;
        for (BigDecimal[] point : points) {
            lat = lat.add(point[0]);
            lon = lon.add(point[1]);
            count++;
        }
        if (count == 0) {
            return null;
        }
        BigDecimal n = BigDecimal.valueOf(count);
        return new BigDecimal[] {lat.divide(n, 6, RoundingMode.HALF_UP), lon.divide(n, 6, RoundingMode.HALF_UP)};
    }
}
