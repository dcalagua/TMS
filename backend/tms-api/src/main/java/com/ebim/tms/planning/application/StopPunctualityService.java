package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.port.StopPunctualityQueriesPort;
import com.ebim.tms.planning.application.port.StopPunctualityQueriesPort.StopRow;
import com.ebim.tms.shared.reference.CarrierLookupPort;
import com.ebim.tms.shared.reference.DestinationLookupPort;
import com.ebim.tms.shared.reference.MasterReference;
import com.ebim.tms.shared.reference.RouteReference;
import com.ebim.tms.shared.reference.RouteReferenceLookupPort;
import com.ebim.tms.shared.reference.VehicleCapacityReference;
import com.ebim.tms.shared.reference.VehicleLookupPort;
import com.ebim.tms.shared.security.CompanyScope;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stop punctuality facts for the predictive delay risk (ADR-036): the served stops a model learns
 * from, and the stops of a day still ahead that it predicts for. Read-only; company-scoped in every
 * statement and by RLS; nothing here judges - the judgement is the caller's.
 *
 * <p>Owned by planning because the facts are planning's (trip, stop, stamped ETA, recorded times,
 * incidents). The intelligence module reads them through this service, never the tables
 * (ModuleBoundaryTest, ADR-035).
 */
@Service
public class StopPunctualityService {

    /** A trip run by a vehicle that belongs to no carrier: our own fleet. */
    public static final String OWN_FLEET = "OWN_FLEET";

    /**
     * One stop with everything a delay model may look at.
     *
     * @param carrierKey     the carrier's id as text, {@value #OWN_FLEET}, or null when nobody runs it yet
     * @param windowEndAt    the window's end on the trip's planning date in the company's zone, or null
     *                       without a window
     * @param previousPlannedDepartureAt the previous stop's stamped departure, or the trip's planned
     *                       departure for the first stop
     * @param previousActualDepartureAt  the same, recorded
     * @param incidents      served stop: incidents open when it arrived; open stop: incidents open now
     */
    public record PunctualityStop(
            UUID tripId,
            String shipmentNumber,
            String tripStatus,
            LocalDate planningDate,
            String carrierKey,
            String carrierName,
            UUID vehicleTypeId,
            String vehicleTypeCode,
            UUID routeId,
            String routeCode,
            UUID zoneId,
            String zoneName,
            UUID destinationId,
            String destinationCode,
            String destinationName,
            UUID stopId,
            int sequence,
            String executionStatus,
            LocalTime windowStart,
            LocalTime windowEnd,
            OffsetDateTime windowEndAt,
            OffsetDateTime etaArrivalAt,
            OffsetDateTime etaDepartureAt,
            OffsetDateTime actualArrivalAt,
            OffsetDateTime actualDepartureAt,
            OffsetDateTime previousPlannedDepartureAt,
            OffsetDateTime previousActualDepartureAt,
            OffsetDateTime tripPlannedDepartureAt,
            OffsetDateTime tripActualDepartureAt,
            int incidents) {
    }

    private final StopPunctualityQueriesPort queries;
    private final CarrierLookupPort carriers;
    private final VehicleLookupPort vehicles;
    private final DestinationLookupPort destinations;
    private final RouteReferenceLookupPort routes;

    public StopPunctualityService(StopPunctualityQueriesPort queries, CarrierLookupPort carriers,
            VehicleLookupPort vehicles, DestinationLookupPort destinations, RouteReferenceLookupPort routes) {
        this.queries = queries;
        this.carriers = carriers;
        this.vehicles = vehicles;
        this.destinations = destinations;
        this.routes = routes;
    }

    /**
     * Served stops (a window and a recorded arrival) of the trips planned between {@code from} and
     * {@code to}, oldest first, at most {@code limit}. Ids only - no names - because a fit keeps
     * counts, not labels.
     */
    @Transactional(readOnly = true)
    public List<PunctualityStop> servedStops(CompanyScope scope, LocalDate from, LocalDate to, int limit) {
        return resolve(scope, queries.served(scope.companyId(), from, to, Math.max(1, limit)), false);
    }

    /**
     * Every stop of the trips of {@code date} that are confirmed, ready or on the road and, when
     * {@code includeOnRoad}, of every trip on the road whatever its date - resolved stops included,
     * so a caller can tell how late the trip is running. With names, for people to read.
     */
    @Transactional(readOnly = true)
    public List<PunctualityStop> openStops(CompanyScope scope, LocalDate date, boolean includeOnRoad, int limit) {
        return resolve(scope, queries.open(scope.companyId(), date, includeOnRoad, Math.max(1, limit)), true);
    }

    /**
     * Cross-tenant, for a scheduled job only: the companies that ran trips since {@code since}. The
     * job then works bound to each company (SystemJobAuthentication).
     */
    @Transactional(readOnly = true)
    public List<UUID> companiesWithTripsRunSince(LocalDate since) {
        return queries.companiesWithTripsRunSince(since);
    }

    private List<PunctualityStop> resolve(CompanyScope scope, List<StopRow> rows, boolean withNames) {
        if (rows.isEmpty()) {
            return List.of();
        }
        UUID companyId = scope.companyId();
        ZoneId zone = scope.zoneId();
        Map<UUID, VehicleCapacityReference> vehicleRefs = lookup(rows.stream().map(StopRow::vehicleId),
                ids -> vehicles.findAllInCompany(ids, companyId));
        Map<UUID, RouteReference> routeRefs = lookup(rows.stream().map(StopRow::routeId),
                ids -> routes.findAllInCompany(ids, companyId));
        Map<UUID, MasterReference> carrierRefs = withNames
                ? lookup(rows.stream().map(StopRow::carrierId), ids -> carriers.findAllInCompany(ids, companyId))
                : Map.of();
        Map<UUID, MasterReference> placeRefs = withNames
                ? lookup(rows.stream().map(StopRow::destinationId),
                        ids -> destinations.findAllInCompany(ids, companyId))
                : Map.of();

        List<PunctualityStop> result = new ArrayList<>(rows.size());
        for (StopRow row : rows) {
            VehicleCapacityReference vehicle = get(vehicleRefs, row.vehicleId());
            RouteReference route = get(routeRefs, row.routeId());
            MasterReference carrier = get(carrierRefs, row.carrierId());
            MasterReference place = get(placeRefs, row.destinationId());
            String carrierKey = row.carrierId() != null ? row.carrierId().toString()
                    : row.vehicleId() != null ? OWN_FLEET : null;
            result.add(new PunctualityStop(row.tripId(), row.shipmentNumber(), row.tripStatus(), row.planningDate(),
                    carrierKey, carrier == null ? null : carrier.name(),
                    vehicle == null ? null : vehicle.vehicleTypeId(), vehicle == null ? null : vehicle.vehicleTypeCode(),
                    row.routeId(), route == null ? null : route.code(),
                    route == null ? null : route.zoneId(), route == null ? null : route.zoneName(),
                    row.destinationId(), place == null ? null : place.code(), place == null ? null : place.name(),
                    row.stopId(), row.sequence(), row.executionStatus(), row.windowStart(), row.windowEnd(),
                    windowEndAt(row, zone), row.etaArrivalAt(), row.etaDepartureAt(), row.actualArrivalAt(),
                    row.actualDepartureAt(), row.previousPlannedDepartureAt(), row.previousActualDepartureAt(),
                    row.tripPlannedDepartureAt(), row.tripActualDepartureAt(), row.incidents()));
        }
        return result;
    }

    /**
     * The window's end as an instant, judged as the carrier scorecard judges it: the window's clock
     * time on the trip's planning date, in the company's zone. A trip with no planning date falls
     * back to the day of its stamped arrival.
     */
    static OffsetDateTime windowEndAt(StopRow row, ZoneId zone) {
        if (row.windowEnd() == null) {
            return null;
        }
        LocalDate day = row.planningDate();
        if (day == null && row.etaArrivalAt() != null) {
            day = row.etaArrivalAt().atZoneSameInstant(zone).toLocalDate();
        }
        return day == null ? null : day.atTime(row.windowEnd()).atZone(zone).toOffsetDateTime();
    }

    private static <T> Map<UUID, T> lookup(Stream<UUID> ids, Function<Set<UUID>, Map<UUID, T>> loader) {
        Set<UUID> wanted = ids.filter(Objects::nonNull).collect(Collectors.toSet());
        return wanted.isEmpty() ? Map.of() : loader.apply(wanted);
    }

    private static <T> T get(Map<UUID, T> map, UUID id) {
        return id == null ? null : map.get(id);
    }
}
