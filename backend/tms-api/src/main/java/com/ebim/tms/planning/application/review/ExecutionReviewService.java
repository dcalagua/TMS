package com.ebim.tms.planning.application.review;

import com.ebim.tms.planning.application.KpiExportFile;
import com.ebim.tms.planning.application.port.ExecutionReviewStorePort;
import com.ebim.tms.planning.application.port.PlanningRunStorePort;
import com.ebim.tms.planning.application.port.TripStorePort;
import com.ebim.tms.planning.application.review.ExecutionReviewAnalyzer.GpsQuality;
import com.ebim.tms.planning.application.review.ExecutionReviewAnalyzer.Place;
import com.ebim.tms.planning.application.review.ExecutionReviewAnalyzer.StopFacts;
import com.ebim.tms.planning.application.review.ExecutionReviewAnalyzer.TripFacts;
import com.ebim.tms.planning.domain.ExecutionFindingType;
import com.ebim.tms.planning.domain.PlanningRun;
import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.planning.domain.TripStop;
import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.api.PageQuery;
import com.ebim.tms.shared.api.PageResponse;
import com.ebim.tms.shared.api.ResourceNotFoundException;
import com.ebim.tms.shared.reference.CarrierLookupPort;
import com.ebim.tms.shared.reference.DestinationLookupPort;
import com.ebim.tms.shared.reference.DriverLookupPort;
import com.ebim.tms.shared.reference.DriverReference;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.LatestPositionPort;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.OriginLookupPort;
import com.ebim.tms.shared.reference.ReportedPosition;
import com.ebim.tms.shared.reference.StopServicePort;
import com.ebim.tms.shared.security.CompanyScope;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * «Retroalimentación de viajes» (ADR-047): how each trip ran, read from facts TMS already keeps, and the
 * reports built on it - the findings of a period, the totals per carrier or driver, and the places whose
 * stored location or service time does not match what happens there.
 *
 * <p>Office analytics: the endpoints need {@code monitoring.transport:read} (no carrier role holds it), and
 * V99's policies keep a carrier session out of the tables. Nothing here moves a lifecycle (ADR-007).
 */
@Service
public class ExecutionReviewService {

    static final int MAX_DAYS = 92;
    static final int MAX_TRACK_POINTS = 6000;
    static final int EXPORT_LIMIT = 20_000;
    private static final TypeReference<Map<String, Object>> DETAIL = new TypeReference<>() {
    };

    private final TripStorePort trips;
    private final PlanningRunStorePort planningRuns;
    private final ExecutionReviewStorePort store;
    private final LatestPositionPort positions;
    private final OriginLookupPort origins;
    private final DestinationLookupPort destinations;
    private final StopServicePort stopService;
    private final CarrierLookupPort carriers;
    private final DriverLookupPort drivers;
    private final ExecutionReviewProperties properties;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @SuppressWarnings("java:S107")
    public ExecutionReviewService(TripStorePort trips, PlanningRunStorePort planningRuns,
            ExecutionReviewStorePort store, LatestPositionPort positions, OriginLookupPort origins,
            DestinationLookupPort destinations, StopServicePort stopService, CarrierLookupPort carriers,
            DriverLookupPort drivers, ExecutionReviewProperties properties, ObjectMapper objectMapper, Clock clock) {
        this.trips = trips;
        this.planningRuns = planningRuns;
        this.store = store;
        this.positions = positions;
        this.origins = origins;
        this.destinations = destinations;
        this.stopService = stopService;
        this.carriers = carriers;
        this.drivers = drivers;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    // -----------------------------------------------------------------------------------------
    // One trip
    // -----------------------------------------------------------------------------------------

    /**
     * The stored review when it is current (the trip completed and the review was made after), else a
     * provisional one computed for this answer and not stored - a GET never writes.
     */
    @Transactional(readOnly = true)
    public ExecutionReviewViews.TripReview review(CompanyScope scope, UUID tripId) {
        Trip trip = trip(scope, tripId);
        var stored = store.review(scope.companyId(), tripId);
        if (stored.isPresent() && trip.actualCompletionAt() != null
                && !stored.get().analyzedAt().isBefore(trip.actualCompletionAt())
                && stored.get().analysisVersion() >= ExecutionReviewAnalyzer.VERSION) {
            return storedView(scope, trip, stored.get());
        }
        Computed computed = compute(scope, trip);
        return new ExecutionReviewViews.TripReview(trip.id(), trip.shipmentNumber(), trip.status(), true,
                OffsetDateTime.now(clock), gps(computed.result().coverage()), computed.plannedKm(), computed.drivenKm(),
                computed.result().findings().stream().map(finding -> view(null, finding)).toList());
    }

    /** Computes and stores the review now (the office's «Recalcular», and the background review). */
    @Transactional
    public ExecutionReviewViews.TripReview recompute(CompanyScope scope, UUID tripId) {
        Trip trip = trip(scope, tripId);
        Computed computed = compute(scope, trip);
        ExecutionReviewAnalyzer.Coverage coverage = computed.result().coverage();
        OffsetDateTime now = OffsetDateTime.now(clock);
        // Never before the completion it reviews, or the next read would think it stale.
        OffsetDateTime analyzedAt = trip.actualCompletionAt() != null && trip.actualCompletionAt().isAfter(now)
                ? trip.actualCompletionAt() : now;
        List<ExecutionReviewStorePort.NewFinding> rows = computed.result().findings().stream()
                .map(finding -> new ExecutionReviewStorePort.NewFinding(finding.stopId(), finding.locationId(),
                        finding.type(), finding.severity(), finding.startedAt(), finding.endedAt(),
                        finding.durationMinutes(), finding.latitude(), finding.longitude(), finding.distanceM(),
                        finding.expectedMinutes(), finding.actualMinutes(), writeDetail(finding.detail())))
                .toList();
        store.replace(scope.companyId(), new ExecutionReviewStorePort.ReviewRow(trip.id(), trip.status().name(),
                coverage.quality().name(), coverage.positionCount(), coverage.coveragePct(),
                coverage.largestGapMinutes(), computed.plannedKm(), computed.drivenKm(), rows.size(),
                ExecutionReviewAnalyzer.VERSION, analyzedAt), rows);
        return storedView(scope, trip, store.review(scope.companyId(), tripId).orElseThrow());
    }

    private record Computed(ExecutionReviewAnalyzer.Result result, BigDecimal plannedKm, BigDecimal drivenKm) {
    }

    private Computed compute(CompanyScope scope, Trip trip) {
        UUID companyId = scope.companyId();
        UUID originId = planningRuns.findByIdAndCompanyId(trip.planningRunId(), companyId)
                .map(PlanningRun::originId).orElse(null);
        Set<UUID> destinationIds = trip.stops().stream().map(TripStop::destinationId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, MasterReference> places = new HashMap<>(destinationIds.isEmpty() ? Map.of()
                : destinations.findAllInCompany(destinationIds, companyId));
        MasterReference origin = originId == null ? null
                : origins.findAllInCompany(Set.of(originId), companyId).get(originId);
        Set<UUID> located = new HashSet<>(destinationIds);
        if (originId != null) {
            located.add(originId);
        }
        Map<UUID, Integer> radii = stopService.findGeofenceRadii(located, companyId);
        Map<UUID, Integer> serviceMinutes = destinationIds.isEmpty() ? Map.of()
                : stopService.findServiceMinutes(destinationIds, companyId);
        Map<UUID, GeoPoint> arrivals = store.arrivalPositions(companyId, trip.id());

        List<StopFacts> stops = trip.stops().stream()
                .sorted(Comparator.comparingInt(TripStop::sequence))
                .map(stop -> new StopFacts(stop.id(), stop.sequence(),
                        place(stop.destinationId(), places.get(stop.destinationId()), radii),
                        serviceMinutes.get(stop.destinationId()), stop.actualArrivalAt(), stop.actualDepartureAt(),
                        stop.executionStatus() == null ? null : stop.executionStatus().name(), arrivals.get(stop.id())))
                .toList();
        TripFacts facts = new TripFacts(trip.id(), trip.plannedDepartureAt(), trip.actualDepartureAt(),
                trip.actualCompletionAt(), originId == null ? null : place(originId, origin, radii), stops);

        List<ReportedPosition> track = trip.actualDepartureAt() == null ? List.of()
                : positions.recentTrack(companyId, trip.id(), MAX_TRACK_POINTS);
        ExecutionReviewAnalyzer.Result result = ExecutionReviewAnalyzer.analyze(facts, track, OffsetDateTime.now(clock),
                properties.thresholds());
        BigDecimal driven = track.isEmpty() ? null
                : positions.drivenKmByTrip(companyId, List.of(trip.id())).get(trip.id());
        return new Computed(result, trip.sequenceResultKm(), driven);
    }

    private static Place place(UUID id, MasterReference reference, Map<UUID, Integer> radii) {
        GeoPoint point = reference == null || !reference.hasCoordinates() ? null
                : GeoPoint.of(reference.latitude(), reference.longitude());
        Integer radius = radii.get(id);
        return new Place(id, reference == null ? null : reference.name(), point, radius == null ? 0 : radius);
    }

    private ExecutionReviewViews.TripReview storedView(CompanyScope scope, Trip trip,
            ExecutionReviewStorePort.ReviewRow row) {
        List<ExecutionReviewStorePort.FindingRow> findings = store.findingsOf(scope.companyId(), trip.id());
        Map<UUID, String> names = placeNames(scope, findings.stream()
                .map(ExecutionReviewStorePort.FindingRow::locationId).filter(Objects::nonNull)
                .collect(Collectors.toSet()));
        return new ExecutionReviewViews.TripReview(trip.id(), trip.shipmentNumber(), trip.status(), false,
                row.analyzedAt(), new ExecutionReviewViews.Gps(GpsQuality.valueOf(row.gpsQuality()),
                        row.positionCount(), row.coveragePct(), row.largestGapMinutes()), row.plannedKm(),
                        row.drivenKm(),
                findings.stream().map(finding -> new ExecutionReviewViews.Finding(finding.id(), finding.type(),
                        finding.severity(), finding.tripStopId(), finding.stopSequence(), finding.locationId(),
                        names.get(finding.locationId()), finding.startedAt(), finding.endedAt(),
                        finding.durationMinutes(), finding.latitude(), finding.longitude(), finding.distanceM(),
                        finding.expectedMinutes(), finding.actualMinutes(), readDetail(finding.detail()))).toList());
    }

    private static ExecutionReviewViews.Finding view(UUID id, ExecutionReviewAnalyzer.Finding finding) {
        return new ExecutionReviewViews.Finding(id, finding.type(), finding.severity(), finding.stopId(),
                finding.stopSequence(), finding.locationId(), finding.locationName(), finding.startedAt(),
                finding.endedAt(), finding.durationMinutes(), finding.latitude(), finding.longitude(),
                finding.distanceM(), finding.expectedMinutes(), finding.actualMinutes(), finding.detail());
    }

    private static ExecutionReviewViews.Gps gps(ExecutionReviewAnalyzer.Coverage coverage) {
        return new ExecutionReviewViews.Gps(coverage.quality(), coverage.positionCount(), coverage.coveragePct(),
                coverage.largestGapMinutes());
    }

    private Trip trip(CompanyScope scope, UUID tripId) {
        return trips.findByIdAndCompanyId(tripId, scope.companyId())
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found."));
    }

    // -----------------------------------------------------------------------------------------
    // Reports
    // -----------------------------------------------------------------------------------------

    /** The period of a report, in the company's zone: [from 00:00, to + 1 day 00:00). */
    public record Period(OffsetDateTime from, OffsetDateTime before) {
    }

    public Period period(CompanyScope scope, LocalDate dateFrom, LocalDate dateTo) {
        ZoneId zone = scope.zoneId();
        LocalDate to = dateTo == null ? LocalDate.now(clock.withZone(zone)) : dateTo;
        LocalDate from = dateFrom == null ? to.minusDays(6) : dateFrom;
        if (from.isAfter(to)) {
            throw new InvalidRequestException("dateFrom must not be after dateTo.");
        }
        if (ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) {
            throw new InvalidRequestException("The period may cover at most " + MAX_DAYS + " days.");
        }
        return new Period(from.atStartOfDay(zone).toOffsetDateTime(), to.plusDays(1).atStartOfDay(zone).toOffsetDateTime());
    }

    @Transactional(readOnly = true)
    public PageResponse<ExecutionReviewViews.FindingRow> findings(CompanyScope scope, LocalDate dateFrom,
            LocalDate dateTo, String type, UUID carrierId, UUID driverId, UUID locationId, PageQuery page) {
        ExecutionReviewStorePort.Filter filter = filter(scope, dateFrom, dateTo, type, carrierId, driverId, locationId);
        List<ExecutionReviewStorePort.FindingRow> rows = store.findingsPage(filter, page.pageSize(), page.offset());
        return PageResponse.of(rows(scope, rows), page, store.findingsCount(filter));
    }

    @Transactional(readOnly = true)
    public KpiExportFile export(CompanyScope scope, LocalDate dateFrom, LocalDate dateTo, String type, UUID carrierId,
            UUID driverId, UUID locationId) {
        ExecutionReviewStorePort.Filter filter = filter(scope, dateFrom, dateTo, type, carrierId, driverId, locationId);
        List<ExecutionReviewViews.FindingRow> rows = rows(scope, store.findingsPage(filter, EXPORT_LIMIT, 0));
        ZoneId zone = scope.zoneId();
        StringBuilder csv = new StringBuilder("﻿");
        csv.append("Despacho;Transportista;Conductor;Tipo;Severidad;Parada;Lugar;Inicio;Fin;Minutos;Distancia m;")
                .append("Minutos planificados;Minutos reales;Latitud;Longitud\n");
        for (ExecutionReviewViews.FindingRow row : rows) {
            csv.append(cell(row.shipmentNumber())).append(';').append(cell(row.carrierName())).append(';')
                    .append(cell(row.driverName())).append(';').append(cell(label(row.type()))).append(';')
                    .append(cell(row.severity().name())).append(';')
                    .append(row.stopSequence() == null ? "" : row.stopSequence()).append(';')
                    .append(cell(row.locationName())).append(';')
                    .append(time(row.startedAt(), zone)).append(';').append(time(row.endedAt(), zone)).append(';')
                    .append(number(row.durationMinutes())).append(';')
                    .append(row.distanceM() == null ? "" : row.distanceM()).append(';')
                    .append(number(row.expectedMinutes())).append(';').append(number(row.actualMinutes())).append(';')
                    .append(number(row.latitude())).append(';').append(number(row.longitude())).append('\n');
        }
        return new KpiExportFile("retroalimentacion-viajes.csv", csv.toString().getBytes(StandardCharsets.UTF_8));
    }

    @Transactional(readOnly = true)
    public ExecutionReviewViews.Summary summary(CompanyScope scope, LocalDate dateFrom, LocalDate dateTo,
            String groupBy) {
        boolean byDriver = "DRIVER".equalsIgnoreCase(groupBy);
        if (groupBy != null && !byDriver && !"CARRIER".equalsIgnoreCase(groupBy)) {
            throw new InvalidRequestException("groupBy must be CARRIER or DRIVER.");
        }
        Period period = period(scope, dateFrom, dateTo);
        UUID companyId = scope.companyId();
        Map<UUID, ExecutionReviewStorePort.TripTotals> tripTotals = new LinkedHashMap<>();
        store.tripTotals(companyId, period.from(), period.before(), byDriver)
                .forEach(row -> tripTotals.put(row.keyId(), row));
        Map<UUID, List<ExecutionReviewStorePort.TypeTotals>> typeTotals = store.typeTotals(companyId, period.from(),
                period.before(), byDriver).stream().collect(Collectors.groupingBy(
                        row -> row.keyId() == null ? NONE : row.keyId()));
        Set<UUID> ids = tripTotals.keySet().stream().filter(Objects::nonNull).collect(Collectors.toSet());
        Map<UUID, String> names = byDriver ? driverNames(scope, ids) : carrierNames(scope, ids);

        List<ExecutionReviewViews.SummaryRow> rows = new ArrayList<>();
        long trips = 0;
        long reviewed = 0;
        long withFindings = 0;
        Map<ExecutionFindingType, Long> allCounts = emptyCounts();
        BigDecimal allMinutes = BigDecimal.ZERO;
        for (ExecutionReviewStorePort.TripTotals totals : tripTotals.values()) {
            Map<ExecutionFindingType, Long> counts = emptyCounts();
            BigDecimal minutes = BigDecimal.ZERO;
            for (ExecutionReviewStorePort.TypeTotals type : typeTotals.getOrDefault(
                    totals.keyId() == null ? NONE : totals.keyId(), List.of())) {
                counts.merge(type.type(), type.count(), Long::sum);
                allCounts.merge(type.type(), type.count(), Long::sum);
                minutes = minutes.add(type.minutesLost());
            }
            allMinutes = allMinutes.add(minutes);
            trips += totals.trips();
            reviewed += totals.reviewedTrips();
            withFindings += totals.tripsWithFindings();
            rows.add(new ExecutionReviewViews.SummaryRow(totals.keyId(),
                    totals.keyId() == null ? null : names.get(totals.keyId()), totals.trips(), totals.reviewedTrips(),
                    totals.tripsWithFindings(), counts, minutes.setScale(1, RoundingMode.HALF_UP)));
        }
        rows.sort(Comparator.comparing(ExecutionReviewViews.SummaryRow::minutesLost).reversed());
        return new ExecutionReviewViews.Summary(rows, new ExecutionReviewViews.SummaryRow(null, null, trips, reviewed,
                withFindings, allCounts, allMinutes.setScale(1, RoundingMode.HALF_UP)));
    }

    /** A key for "no carrier / no driver" in a grouping map. */
    private static final UUID NONE = new UUID(0, 0);

    @Transactional(readOnly = true)
    public List<ExecutionReviewViews.LocationRow> locations(CompanyScope scope, LocalDate dateFrom, LocalDate dateTo,
            boolean onlyIssues) {
        Period period = period(scope, dateFrom, dateTo);
        UUID companyId = scope.companyId();
        Map<UUID, List<ExecutionReviewStorePort.Visit>> byLocation = store.visits(companyId, period.from(),
                period.before()).stream().filter(visit -> visit.locationId() != null)
                .collect(Collectors.groupingBy(ExecutionReviewStorePort.Visit::locationId, LinkedHashMap::new,
                        Collectors.toList()));
        if (byLocation.isEmpty()) {
            return List.of();
        }
        Map<UUID, MasterReference> places = destinations.findAllInCompany(byLocation.keySet(), companyId);
        Map<UUID, Integer> planned = stopService.findServiceMinutes(byLocation.keySet(), companyId);
        int mismatch = properties.locationMismatchM();
        List<ExecutionReviewViews.LocationRow> rows = new ArrayList<>();
        byLocation.forEach((locationId, visits) -> {
            MasterReference place = places.get(locationId);
            List<ExecutionReviewStorePort.Visit> measured = visits.stream()
                    .filter(visit -> visit.latitude() != null && visit.longitude() != null).toList();
            List<Double> distances = place == null || !place.hasCoordinates() ? List.of() : measured.stream()
                    .map(visit -> ExecutionReviewAnalyzer.haversine(visit.latitude().doubleValue(),
                            visit.longitude().doubleValue(), place.latitude().doubleValue(),
                            place.longitude().doubleValue()))
                    .toList();
            Double median = median(distances);
            int mismatches = (int) distances.stream().filter(distance -> distance > mismatch).count();
            BigDecimal suggestedLat = null;
            BigDecimal suggestedLon = null;
            if (measured.size() >= 2 && median != null && median > mismatch) {
                suggestedLat = scale(median(measured.stream().map(visit -> visit.latitude().doubleValue()).toList()));
                suggestedLon = scale(median(measured.stream().map(visit -> visit.longitude().doubleValue()).toList()));
            }
            List<Long> served = visits.stream()
                    .filter(visit -> visit.arrivedAt() != null && visit.departedAt() != null)
                    .map(visit -> Duration.between(visit.arrivedAt(), visit.departedAt()).toSeconds()).toList();
            BigDecimal average = served.isEmpty() ? null : BigDecimal.valueOf(
                    served.stream().mapToLong(Long::longValue).average().orElse(0) / 60.0).setScale(1, RoundingMode.HALF_UP);
            Integer plannedMinutes = planned.get(locationId);
            boolean longWaits = average != null && plannedMinutes != null
                    && average.doubleValue() > plannedMinutes + properties.waitToleranceMinutes();
            if (onlyIssues && mismatches == 0 && suggestedLat == null && !longWaits) {
                return;
            }
            rows.add(new ExecutionReviewViews.LocationRow(locationId, place == null ? null : place.code(),
                    place == null ? null : place.name(), place == null ? null : place.latitude(),
                    place == null ? null : place.longitude(), visits.size(), measured.size(),
                    median == null ? null : (int) Math.round(median), mismatches, suggestedLat, suggestedLon,
                    plannedMinutes, average));
        });
        rows.sort(Comparator.comparingInt(ExecutionReviewViews.LocationRow::mismatchVisits).reversed()
                .thenComparing(row -> row.name() == null ? "" : row.name()));
        return rows;
    }

    private ExecutionReviewStorePort.Filter filter(CompanyScope scope, LocalDate dateFrom, LocalDate dateTo,
            String type, UUID carrierId, UUID driverId, UUID locationId) {
        Period period = period(scope, dateFrom, dateTo);
        return new ExecutionReviewStorePort.Filter(scope.companyId(), period.from(), period.before(),
                findingType(type), carrierId, driverId, locationId);
    }

    private static ExecutionFindingType findingType(String requested) {
        if (requested == null || requested.isBlank()) {
            return null;
        }
        try {
            return ExecutionFindingType.valueOf(requested.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            throw new InvalidRequestException("type must be one of "
                    + Arrays.toString(ExecutionFindingType.values()) + ".");
        }
    }

    private List<ExecutionReviewViews.FindingRow> rows(CompanyScope scope,
            List<ExecutionReviewStorePort.FindingRow> rows) {
        Map<UUID, String> carrierNames = carrierNames(scope, rows.stream()
                .map(ExecutionReviewStorePort.FindingRow::carrierId).filter(Objects::nonNull)
                .collect(Collectors.toSet()));
        Map<UUID, String> driverNames = driverNames(scope, rows.stream()
                .map(ExecutionReviewStorePort.FindingRow::driverId).filter(Objects::nonNull)
                .collect(Collectors.toSet()));
        Map<UUID, String> placeNames = placeNames(scope, rows.stream()
                .map(ExecutionReviewStorePort.FindingRow::locationId).filter(Objects::nonNull)
                .collect(Collectors.toSet()));
        return rows.stream().map(row -> new ExecutionReviewViews.FindingRow(row.id(), row.type(), row.severity(),
                row.tripStopId(), row.stopSequence(), row.locationId(), placeNames.get(row.locationId()),
                row.startedAt(), row.endedAt(), row.durationMinutes(), row.latitude(), row.longitude(),
                row.distanceM(), row.expectedMinutes(), row.actualMinutes(), readDetail(row.detail()), row.tripId(),
                row.shipmentNumber(), row.carrierId(), carrierNames.get(row.carrierId()), row.driverId(),
                driverNames.get(row.driverId()))).toList();
    }

    private Map<UUID, String> carrierNames(CompanyScope scope, Set<UUID> ids) {
        Map<UUID, String> names = new HashMap<>();
        if (!ids.isEmpty()) {
            carriers.findAllInCompany(ids, scope.companyId()).forEach((id, carrier) -> names.put(id, carrier.name()));
        }
        return names;
    }

    private Map<UUID, String> driverNames(CompanyScope scope, Set<UUID> ids) {
        Map<UUID, String> names = new HashMap<>();
        if (!ids.isEmpty()) {
            Map<UUID, DriverReference> found = drivers.findAllInCompany(ids, scope.companyId());
            found.forEach((id, driver) -> names.put(id, driver.fullName()));
        }
        return names;
    }

    /** A place may be a destination or the origin: both ports, one batched call each. */
    private Map<UUID, String> placeNames(CompanyScope scope, Collection<UUID> ids) {
        Map<UUID, String> names = new HashMap<>();
        if (ids.isEmpty()) {
            return names;
        }
        Set<UUID> wanted = Set.copyOf(ids);
        origins.findAllInCompany(wanted, scope.companyId()).forEach((id, place) -> names.put(id, place.name()));
        destinations.findAllInCompany(wanted, scope.companyId()).forEach((id, place) -> names.put(id, place.name()));
        return names;
    }

    private static Map<ExecutionFindingType, Long> emptyCounts() {
        Map<ExecutionFindingType, Long> counts = new EnumMap<>(ExecutionFindingType.class);
        for (ExecutionFindingType type : ExecutionFindingType.values()) {
            counts.put(type, 0L);
        }
        return counts;
    }

    private String writeDetail(Map<String, Object> detail) {
        if (detail == null || detail.isEmpty()) {
            return null;
        }
        try {
            String json = objectMapper.writeValueAsString(detail);
            return json.length() > 2000 ? null : json;
        } catch (JacksonException unwritable) {
            return null;
        }
    }

    private Map<String, Object> readDetail(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, DETAIL);
        } catch (JacksonException unreadable) {
            return Map.of();
        }
    }

    private static Double median(List<Double> values) {
        if (values.isEmpty()) {
            return null;
        }
        List<Double> sorted = values.stream().sorted().toList();
        int middle = sorted.size() / 2;
        return sorted.size() % 2 == 1 ? sorted.get(middle) : (sorted.get(middle - 1) + sorted.get(middle)) / 2;
    }

    private static BigDecimal scale(Double coordinate) {
        return coordinate == null ? null : BigDecimal.valueOf(coordinate).setScale(6, RoundingMode.HALF_UP);
    }

    static String label(ExecutionFindingType type) {
        return switch (type) {
            case LONG_STOP -> "Detención prolongada";
            case SLOW_MOVEMENT -> "Tránsito lento (congestión probable)";
            case CUSTOMER_WAIT -> "Espera en el cliente";
            case DEPOT_DELAY -> "Salida tardía del almacén";
            case OUT_OF_SEQUENCE -> "Parada fuera de orden";
            case ARRIVAL_NOT_MARKED -> "Llegada no marcada";
            case LOCATION_MISMATCH -> "Ubicación del cliente a verificar";
        };
    }

    private static String cell(String value) {
        if (value == null) {
            return "";
        }
        String clean = value.replace("\r", " ").replace("\n", " ");
        // A leading = + - @ would be read as a formula by a spreadsheet.
        if (!clean.isEmpty() && "=+-@".indexOf(clean.charAt(0)) >= 0) {
            clean = "'" + clean;
        }
        return clean.contains(";") || clean.contains("\"") ? "\"" + clean.replace("\"", "\"\"") + "\"" : clean;
    }

    private static String time(OffsetDateTime value, ZoneId zone) {
        return value == null ? "" : value.atZoneSameInstant(zone).toLocalDateTime().truncatedTo(ChronoUnit.MINUTES)
                .toString().replace('T', ' ');
    }

    private static String number(BigDecimal value) {
        return value == null ? "" : value.toPlainString();
    }
}
