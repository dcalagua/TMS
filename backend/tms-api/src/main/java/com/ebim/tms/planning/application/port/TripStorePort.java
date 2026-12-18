package com.ebim.tms.planning.application.port;

import com.ebim.tms.planning.application.TripFilter;
import com.ebim.tms.planning.domain.Trip;
import com.ebim.tms.planning.domain.TripStatus;
import com.ebim.tms.shared.api.PageQuery.SortTerm;
import com.ebim.tms.shared.api.PageResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where trips (shipments) are kept ({@code tms.trip}). Implemented in {@code infrastructure} over the JPA
 * repository; the method names are the repository's on purpose, so the query each one runs is obvious from
 * the call site.
 */
public interface TripStorePort {

    /**
     * Trip counts for a whole page of planning runs in one grouped query - never one count per
     * run row (the N+1 discipline {@code RouteService.loadByIds} established).
     */
    List<TripCount> countByPlanningRunIds(Collection<UUID> runIds, TripStatus excludedStatus);

    /**
     * The day's trips grouped by state, in one query - "what leaves today, and how far along is
     * it". States with no trip are simply absent, so callers default them to zero rather than the
     * query padding six rows it did not find.
     */
    List<TripStatusCount> countByStatusForDay(UUID companyId, LocalDate date);

    /**
     * The range's trips grouped by operating day <em>and</em> state, with the two departure counts
     * that day's punctuality is computed from - one statement behind the whole shipments section of
     * the report and the whole daily series.
     *
     * <p>Grouped by both rather than by date alone so the report has one source for two questions
     * ("how many shipments ran on the 14th" and "how many were cancelled all quarter"): the caller
     * sums across states for the first and across dates for the second, and the two can therefore
     * not disagree. Days with no trip are absent, which is what lets the caller tell an operating
     * day with nothing on it from one outside the range.
     *
     * <p><b>Punctuality is measured, never assumed.</b> {@code departuresMeasured} counts only
     * trips that carry <em>both</em> instants, because a shipment nobody recorded a departure for
     * is not an on-time departure and must not be able to flatter the percentage by sitting in the
     * denominator. {@code departuresLate} is strictly {@code actual > planned}, with no grace
     * period, for the reason {@code DepartureDelay}'s header gives - and both are computed here
     * rather than in Java so a quarter's worth of trips never leaves the database.
     */
    List<TripDailyStatusCount> countDailyByStatusForRange(UUID companyId, LocalDate from, LocalDate to);

    /**
     * Trips that left after the plan said they would - the measured half of "which ones are late"
     * ({@code DepartureDelay}).
     *
     * <p>Strictly {@code actual > planned}, with no tolerance: V1 has no grace period, for the
     * reason {@code DepartureDelay}'s header gives. The {@code IS NOT NULL} on the planned side is
     * redundant against SQL's null comparison and kept because the rule being expressed is "both
     * instants are on file", which is what a reader needs to see.
     */
    long countDepartedLateForDay(UUID companyId, LocalDate date);

    /**
     * Trips that were due to leave and still have not - the unmeasured half of "which ones are
     * late", and the one a dispatcher can still do something about.
     *
     * <p>{@code statuses} is always {@code DepartureDelay.AWAITING_DEPARTURE} in production use;
     * it is a parameter so this count and the per-row verdict cannot drift apart, not so a caller
     * can choose a different rule.
     */
    long countOverdueDepartureForDay(UUID companyId, LocalDate date, OffsetDateTime now,
            Collection<TripStatus> statuses);

    /**
     * The same pre-check for the driver ({@code TripService.requireDriverNotDoubleBooked}), backed
     * by {@code uq_trip_driver_active_planning_date} (migration V26). Separate from the vehicle
     * one rather than parameterised over a column name: a derived query is what makes the index
     * it mirrors legible, and the two rules can diverge (a truck could be re-crewed; a person
     * cannot be in two cabs).
     */
    boolean existsByCompanyIdAndDriverIdAndPlanningDateAndStatusNotAndIdNot(UUID companyId, UUID driverId,
            LocalDate planningDate, TripStatus excludedStatus, UUID excludedTripId);

    /**
     * The double-booking pre-check ({@code TripService.requireVehicleNotDoubleBooked}): is this
     * vehicle already on another non-cancelled trip the same planning date? The database's own
     * copy of the same rule is {@code uq_trip_vehicle_active_planning_date} (migration V16) - this
     * is the caller-facing check that runs first, the index is the concurrency backstop.
     *
     * <p>Two forms rather than one with a nullable exclusion, and deliberately so. A caller that
     * is <em>editing</em> a trip has to exclude that trip or it would collide with itself; a
     * caller that is <em>creating</em> one has no id to exclude yet. Passing a freshly generated
     * random UUID for the second case reads as "exclude this trip" while meaning "exclude
     * nothing", and a reader has to reconstruct the argument that no random UUID can collide
     * before they can believe the line. The question is different, so the method is.
     */
    boolean existsByCompanyIdAndVehicleIdAndPlanningDateAndStatusNot(UUID companyId, UUID vehicleId,
            LocalDate planningDate, TripStatus excludedStatus);

    /** The same question asked from an existing trip, which must not collide with itself. */
    boolean existsByCompanyIdAndVehicleIdAndPlanningDateAndStatusNotAndIdNot(UUID companyId, UUID vehicleId,
            LocalDate planningDate, TripStatus excludedStatus, UUID excludedTripId);

    List<Trip> findAllById(Iterable<UUID> ids);

    /**
     * Shipments agreed with a carrier that does not own the vehicle on them (V42, JOB 12).
     *
     * <p>These <b>cannot depart</b> - {@code ck_trip_departed_carrier_matches_vehicle} sees to that
     * - and until now nothing said so before a dispatcher tried. Restricted to the states where it
     * still matters: a cancelled shipment is not going anywhere anyway, and one already in transit
     * resolved it or never had it.
     */
    List<Trip> findAwaitingCarrierVehicleForDay(UUID companyId, LocalDate date,
            Collection<TripStatus> statuses);

    /**
     * Today's shipments that have not left yet, with a vehicle or a driver on them.
     *
     * <p>The candidate set for the availability check (V42): whether any of them is booked into the
     * workshop or has a driver off sick is a question for the fleet module, through
     * {@code ResourceAvailabilityPort}, and is asked per shipment rather than in SQL because the
     * blocks live in another module's table.
     */
    List<Trip> findAwaitingDepartureWithResourcesForDay(UUID companyId, LocalDate date,
            Collection<TripStatus> statuses);

    /**
     * The day's trips in the given states, capped by {@code limit} - what the "most loaded
     * vehicles" panel ranks and what the exception and stop panels resolve their shipment numbers
     * from.
     *
     * <p>Capacity utilisation cannot be ranked in SQL: a draft trip's limit lives on the vehicle
     * master, which planning reaches only through {@code VehicleLookupPort}
     * ({@code docs/domain/CAPACITY_MODEL.md}). So the rows are loaded and ranked in Java, and the
     * cap is what keeps that honest - the set is bounded by the fleet in normal use (one trip per
     * vehicle per day, migration V16), and the cap is the backstop for a day that is not normal.
     */
    List<Trip> findByCompanyIdAndPlanningDateAndStatusIn(UUID companyId, LocalDate planningDate,
            Collection<TripStatus> statuses, int limit);

    /**
     * The trips of a period by planning date, for the carbon footprint report (V73): every status but
     * {@code excluded}, oldest first, capped by {@code limit}.
     */
    List<Trip> findByCompanyIdAndPlanningDateBetweenAndStatusNotOrderByPlanningDateAscIdAsc(UUID companyId,
            LocalDate from, LocalDate to, TripStatus excluded, int limit);

    Optional<Trip> findByIdAndCompanyId(UUID id, UUID companyId);

    /**
     * The same row lock, plus a version increment applied at once
     * ({@code SELECT ... FOR UPDATE} followed by {@code UPDATE trip SET version = version + 1}).
     *
     * <p>Used by the operations that change what a trip <em>carries</em> rather than what its own
     * row says - assigning, removing, moving an order, reordering stops. Those never dirty a trip
     * column, so without this the trip's version would stay put while its load changed underneath
     * every planner holding the board, and a stale vehicle change would be accepted as current.
     *
     * <p>Deliberately not used by {@code updateVehicle}/{@code cancel}: those compare the caller's
     * version against the persisted one first, and a lock that increments before that comparison
     * would make every such request conflict with itself.
     */
    Optional<Trip> findByIdAndCompanyIdForAssignment(UUID id, UUID companyId);

    /**
     * The serialization point of the whole module: every mutation that changes what a trip
     * carries takes this lock first, so two planners assigning different orders to the same trip
     * cannot both read "there is room" and then both write. {@code SELECT ... FOR UPDATE} on one
     * row - not a table lock, not a giant trigger, and short enough to hold for the length of one
     * assignment.
     *
     * <p>Callers that lock two trips (a move) must lock them in a deterministic order - see
     * {@code TripService.moveOrder}, which sorts by id - or two opposite moves would deadlock.
     */
    Optional<Trip> findByIdAndCompanyIdForUpdate(UUID id, UUID companyId);

    /**
     * Resolves a set of trips inside the company, for a panel that starts from something else -
     * an exception, a stop - and needs the shipment it belongs to. Company-scoped like every other
     * finder here, even though the rows that produced the ids were already scoped: a repository
     * method that could be called with an unscoped id set is one refactor away from being.
     */
    List<Trip> findByIdInAndCompanyId(Collection<UUID> ids, UUID companyId);

    List<Trip> findByPlanningRunIdOrderByTripNumberAsc(UUID planningRunId);

    /**
     * Resolves a trip by its external identity rather than its internal id - the lookup key of
     * the outbound Shipment integration (job 08), where a partner never learns {@code trip.id}.
     * See {@code docs/domain/SHIPMENT_V2.md} on why {@code shipmentNumber} exists.
     */
    Optional<Trip> findByShipmentNumberAndCompanyId(String shipmentNumber, UUID companyId);

    /**
     * {@link #findByShipmentNumberAndCompanyId} under the row lock, in one statement. Resolving by
     * number and then locking by id would hand back the entity read before the lock - stale if a
     * person dispatched the trip in between - and the external dispatch would act on a status that
     * is no longer true (ADR-013 section 3: exactly one dispatch).
     */
    Optional<Trip> findByShipmentNumberAndCompanyIdForUpdate(String shipmentNumber, UUID companyId);

    /**
     * A trip's status and shipment number without loading the entity (V95, ADR-043): «Reprogramar»
     * judges every trip of an order first and locks only the ones it will change, and a trip already in
     * the persistence context would not take {@link #findByIdAndCompanyIdForAssignment}'s version bump.
     */
    Optional<TripStatusRow> findStatusRow(UUID id, UUID companyId);

    /**
     * The next trip number inside a run. Read while the run row is locked by the caller
     * ({@code PlanningRunService}/{@code TripService} hold the run's optimistic version and the
     * uniqueness constraint {@code uq_trip_run_number} is the backstop), so two concurrent
     * creates cannot both take the same number.
     */
    int maxTripNumber(UUID planningRunId);

    /**
     * The next value of {@code tms.shipment_number_seq} - {@code TripService} formats it into
     * {@code shipment_number} (migration V19). A plain {@code nextval()} call, not an entity
     * read, so it never participates in optimistic locking or the persistence context - the same
     * shape as {@code PlanningRunRepository.nextPlanNumberValue}.
     */
    long nextShipmentNumberValue();

    Trip save(Trip entity);

    /** Inserts or updates and flushes at once, so a constraint violation surfaces at this call. */
    Trip saveAndFlush(Trip entity);

    /**
     * What route sequence optimisation saved (V78, ADR-034) over a range of planning dates, per day
     * and vehicle: the trips whose current stop order an optimiser proposal set ({@code OPTIMIZED}),
     * with the run kilometres just before and just after it. A trip resequenced by hand
     * ({@code MANUAL}) is not counted. {@code savedKm} adds only the trips that got shorter, so a
     * longer order a planner chose for another reason never reads as a negative saving. For the AI
     * hub's «Valor generado» (ADR-035 addendum).
     */
    List<SequenceSavingRow> sequenceSavings(UUID companyId, LocalDate from, LocalDate to, TripStatus excluded);

    TripUtilizationTotals utilizationForRange(UUID companyId, LocalDate from, LocalDate to);

    // Spring Data projections: declared here so the application reads the rows without knowing the
    // repository; the repository returns them.

    /** See {@link #findStatusRow}. */
    interface TripStatusRow {
        TripStatus getStatus();

        String getShipmentNumber();
    }

    interface TripCount {
        UUID getRunId();

        long getTripCount();
    }

    /** The projection behind {@link #sequenceSavings}. */
    interface SequenceSavingRow {
        LocalDate getPlanningDate();

        UUID getVehicleId();

        long getTrips();

        BigDecimal getBaselineKm();

        BigDecimal getResultKm();

        BigDecimal getSavedKm();
    }

    interface TripDailyStatusCount {
        LocalDate getPlanningDate();

        TripStatus getStatus();

        long getTripCount();

        long getDeparturesMeasured();

        long getDeparturesLate();
    }

    /**
     * The projection behind {@link #utilizationForRange}. The aliases in that query are quoted so
     * PostgreSQL preserves their case and each one matches a getter here exactly - an unquoted
     * alias is folded to lower case and would arrive as {@code weightcapacity}.
     */
    interface TripUtilizationTotals {
        long getTrips();

        BigDecimal getWeightCapacity();

        BigDecimal getWeightUsed();

        BigDecimal getVolumeCapacity();

        BigDecimal getVolumeUsed();

        BigDecimal getPalletCapacity();

        BigDecimal getPalletsUsed();
    }

    /**
     * One page of the company's trips that match the filter, in the order given. The order is the service's
     * decision (its sortable properties and default); the store only runs it.
     */
    PageResponse<Trip> findPage(UUID companyId, TripFilter filter, List<SortTerm> order, int page, int size);

    interface TripStatusCount {
        TripStatus getStatus();

        long getTripCount();
    }
}
