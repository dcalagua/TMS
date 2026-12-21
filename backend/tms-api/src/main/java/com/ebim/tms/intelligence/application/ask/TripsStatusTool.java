package com.ebim.tms.intelligence.application.ask;

import com.ebim.tms.intelligence.domain.AiToolDefinition;
import com.ebim.tms.planning.application.ControlTowerExceptionView;
import com.ebim.tms.planning.application.ControlTowerFilter;
import com.ebim.tms.planning.application.ControlTowerService;
import com.ebim.tms.planning.application.ControlTowerStopView;
import com.ebim.tms.planning.application.ControlTowerSummaryView;
import com.ebim.tms.planning.application.ControlTowerTripView;
import com.ebim.tms.planning.application.ControlTowerView;
import com.ebim.tms.planning.application.LiveFleetService;
import com.ebim.tms.planning.application.LiveFleetView;
import com.ebim.tms.shared.api.PageQuery;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * "¿Qué viajes están atrasados hoy y por qué?" - the control tower's day (counters, the trips with
 * a problem and the reason codes) and, for today, the live fleet's schedule verdicts. Reads
 * {@link ControlTowerService} and {@link LiveFleetService}, the two monitoring screens.
 *
 * <p>The "why" is told with codes the screens show: departure verdict and delay, stops past their
 * window, open incident <em>types</em> (never their free-text notes), and the live ETA against the
 * next stop's window. No driver, plate or address.
 */
@Component
public class TripsStatusTool implements AskTool {

    private static final Logger log = LoggerFactory.getLogger(TripsStatusTool.class);

    static final int MAX_TRIPS = 15;
    static final int MAX_STOPS = 10;
    static final int BOARD_PAGE = 100;

    private final ControlTowerService controlTowerService;
    private final LiveFleetService liveFleetService;

    public TripsStatusTool(ControlTowerService controlTowerService, LiveFleetService liveFleetService) {
        this.controlTowerService = controlTowerService;
        this.liveFleetService = liveFleetService;
    }

    @Override
    public AiToolDefinition definition() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("date", AskArgs.dateProperty("Operating day to inspect. Default: today."));
        properties.put("onlyProblems", AskArgs.booleanProperty(
                "true (default) lists only trips that departed late, are overdue, have stops past their window or "
                        + "open incidents; false lists every trip of the day (top " + MAX_TRIPS + ")."));
        return new AiToolDefinition("trips_status",
                "Trips (shipments) of one operating day with their delays and the reasons: day counters, trips that "
                        + "departed late or are overdue, stops past their service window, open incident types, and - for "
                        + "today - the live fleet's on-time / at-risk / late verdict per vehicle on the road. Call this "
                        + "for questions about late, delayed or problematic trips, today's operation, or the control tower.",
                AskArgs.object(properties, List.of()));
    }

    @Override
    public Permission permission() {
        return Permission.MONITORING_TRANSPORT_READ;
    }

    @Override
    public AskToolOutput execute(CompanyScope scope, Map<String, Object> input) {
        AskArgs args = new AskArgs(input);
        LocalDate date = args.date(scope, "date", scope.today());
        boolean onlyProblems = args.bool("onlyProblems", true);

        ControlTowerFilter filter = new ControlTowerFilter(date, null, null, null);
        ControlTowerView tower = controlTowerService.overview(scope, filter);
        PageResponse<ControlTowerTripView> board = controlTowerService.board(scope, filter,
                new PageQuery(0, BOARD_PAGE, null));

        Map<UUID, List<String>> exceptionTypesByTrip = tower.openExceptions().stream()
                .filter(exception -> exception.tripId() != null && exception.exceptionType() != null)
                .collect(Collectors.groupingBy(ControlTowerExceptionView::tripId, LinkedHashMap::new,
                        Collectors.mapping(exception -> exception.exceptionType().name(),
                                Collectors.collectingAndThen(Collectors.toList(),
                                        types -> types.stream().distinct().toList()))));

        List<ControlTowerTripView> candidates = board.content().stream()
                .filter(row -> !onlyProblems || isProblem(row))
                .sorted(Comparator.comparingLong(TripsStatusTool::severity).reversed())
                .toList();
        List<Map<String, Object>> trips = candidates.stream().limit(MAX_TRIPS)
                .map(row -> trip(row, exceptionTypesByTrip.getOrDefault(row.trip().id(), List.of())))
                .toList();

        List<Map<String, Object>> stops = tower.outstandingStops().stream()
                .filter(stop -> stop.minutesPastWindow() != null && stop.minutesPastWindow() > 0)
                .sorted(Comparator.comparing(ControlTowerStopView::minutesPastWindow).reversed())
                .limit(MAX_STOPS)
                .map(TripsStatusTool::stop)
                .toList();

        Map<String, Long> exceptionsByType = new TreeMap<>(tower.openExceptions().stream()
                .filter(exception -> exception.exceptionType() != null)
                .collect(Collectors.groupingBy(exception -> exception.exceptionType().name(), Collectors.counting())));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("date", date.toString());
        data.put("summary", summary(tower.summary()));
        data.put("openIncidentsByType", exceptionsByType);
        data.put(onlyProblems ? "problemTrips" : "trips", trips);
        data.put(onlyProblems ? "problemTripsTotal" : "tripsTotal",
                onlyProblems ? candidates.size() : board.totalElements());
        data.put("stopsPastWindow", stops);

        List<AskView.Link> links = new ArrayList<>();
        links.add(new AskView.Link("Torre de control", "/control-tower?date=" + date));
        if (date.equals(scope.today())) {
            Map<String, Object> live = liveFleet(scope);
            if (live != null) {
                data.put("liveFleet", live);
                links.add(new AskView.Link("Mapa de flota en vivo", "/live-map"));
            }
        }
        candidates.stream().limit(3).forEach(row -> links.add(new AskView.Link(
                "Envío " + Objects.requireNonNullElse(row.trip().shipmentNumber(), "#" + row.trip().tripNumber()),
                "/trips/" + row.trip().id())));
        return new AskToolOutput(data, trips.size() + stops.size(), links);
    }

    static boolean isProblem(ControlTowerTripView row) {
        String departure = row.departureTimeliness() == null ? "" : row.departureTimeliness().name();
        return "LATE".equals(departure) || "OVERDUE".equals(departure) || row.stopsPastWindow() > 0
                || row.openExceptions() > 0;
    }

    /** Overdue and stops past window first, then incidents, then a late departure. */
    private static long severity(ControlTowerTripView row) {
        String departure = row.departureTimeliness() == null ? "" : row.departureTimeliness().name();
        return row.stopsPastWindow() * 1000L + row.openExceptions() * 100L
                + ("OVERDUE".equals(departure) ? 500 : 0)
                + ("LATE".equals(departure) ? 50 + Math.min(49, nz(row.departureDelayMinutes()) / 10) : 0);
    }

    private static Map<String, Object> trip(ControlTowerTripView row, List<String> exceptionTypes) {
        Map<String, Object> trip = new LinkedHashMap<>();
        trip.put("shipment", row.trip().shipmentNumber());
        trip.put("tripNumber", row.trip().tripNumber());
        trip.put("status", row.trip().status() == null ? null : row.trip().status().name());
        trip.put("carrier", row.trip().carrierName());
        trip.put("origin", row.trip().originCode());
        trip.put("departure", row.departureTimeliness() == null ? null : row.departureTimeliness().name());
        trip.put("departureDelayMinutes", row.departureDelayMinutes());
        trip.put("stopsResolved", row.stopsResolved());
        trip.put("stopsTotal", row.stopsTotal());
        trip.put("stopsPastWindow", row.stopsPastWindow());
        trip.put("nextStopSequence", row.nextStopSequence());
        trip.put("nextStopDueAt", row.nextStopDueAt() == null ? null : row.nextStopDueAt().toString());
        trip.put("openIncidents", row.openExceptions());
        trip.put("openIncidentTypes", exceptionTypes);
        return trip;
    }

    private static Map<String, Object> stop(ControlTowerStopView stop) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("shipment", stop.shipmentNumber());
        view.put("sequence", stop.sequence());
        view.put("destinationCode", stop.destinationCode());
        view.put("destinationName", stop.destinationName());
        view.put("status", stop.executionStatus() == null ? null : stop.executionStatus().name());
        view.put("windowEnd", stop.serviceWindowEnd() == null ? null : stop.serviceWindowEnd().toString());
        view.put("minutesPastWindow", stop.minutesPastWindow());
        return view;
    }

    private static Map<String, Object> summary(ControlTowerSummaryView summary) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("tripsDraft", summary.tripsDraft());
        view.put("tripsScheduled", summary.tripsScheduled());
        view.put("tripsInTransit", summary.tripsInTransit());
        view.put("tripsCompleted", summary.tripsCompleted());
        view.put("tripsCancelled", summary.tripsCancelled());
        view.put("tripsDepartedLate", summary.tripsDepartedLate());
        view.put("tripsOverdue", summary.tripsOverdue());
        view.put("openIncidents", summary.openExceptions());
        view.put("outstandingStops", summary.outstandingStops());
        view.put("stopsPastWindow", summary.stopsPastWindow());
        view.put("ordersUnplanned", summary.ordersUnplanned());
        view.put("blockedShipments", summary.blockedShipments());
        return view;
    }

    /** Today's vehicles on the road; a failure here costs the live part only. */
    private Map<String, Object> liveFleet(CompanyScope scope) {
        LiveFleetView fleet;
        try {
            fleet = liveFleetService.fleet(scope);
        } catch (RuntimeException failed) {
            log.warn("Ask TMS could not read the live fleet: {}", failed.getClass().getSimpleName());
            return null;
        }
        Map<String, Object> live = new LinkedHashMap<>();
        live.put("onRoad", fleet.totals().total());
        live.put("onTime", fleet.totals().onTime());
        live.put("atRisk", fleet.totals().atRisk());
        live.put("late", fleet.totals().late());
        live.put("noSignal", fleet.totals().noSignal());
        live.put("lateOrAtRisk", fleet.vehicles().stream()
                .filter(vehicle -> vehicle.state() != null
                        && ("LATE".equals(vehicle.state().name()) || "AT_RISK".equals(vehicle.state().name())))
                .sorted(Comparator.comparingLong((LiveFleetView.Vehicle vehicle) ->
                        vehicle.nextStop() == null ? 0 : vehicle.nextStop().minutesLate()).reversed())
                .limit(MAX_STOPS)
                .map(TripsStatusTool::vehicle)
                .toList());
        return live;
    }

    private static Map<String, Object> vehicle(LiveFleetView.Vehicle vehicle) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("shipment", vehicle.shipmentNumber());
        view.put("carrier", vehicle.carrierName());
        view.put("state", vehicle.state() == null ? null : vehicle.state().name());
        view.put("signal", vehicle.signal() == null ? null : vehicle.signal().name());
        view.put("stopsDone", vehicle.stopsDone());
        view.put("stopsTotal", vehicle.stopsTotal());
        view.put("openIncidents", vehicle.openIncidents());
        if (vehicle.nextStop() != null) {
            view.put("nextStopSequence", vehicle.nextStop().sequence());
            view.put("nextStopName", vehicle.nextStop().name());
            view.put("nextStopWindowEnd", vehicle.nextStop().windowEnd() == null ? null
                    : vehicle.nextStop().windowEnd().toString());
            OffsetDateTime eta = vehicle.nextStop().etaAt();
            view.put("nextStopEta", eta == null ? null : eta.toString());
            view.put("etaBasis", vehicle.nextStop().etaBasis() == null ? null
                    : vehicle.nextStop().etaBasis().name());
            view.put("minutesLate", vehicle.nextStop().minutesLate());
        }
        return view;
    }

    private static long nz(Long value) {
        return value == null ? 0 : value;
    }
}
