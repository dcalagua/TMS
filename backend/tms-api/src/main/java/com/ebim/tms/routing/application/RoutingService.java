package com.ebim.tms.routing.application;

import com.ebim.tms.routing.application.port.FallbackRoutingProviderPort;
import com.ebim.tms.routing.application.port.RoutingProviderPort;
import com.ebim.tms.routing.application.port.TravelEstimateBulkCachePort;
import com.ebim.tms.routing.application.port.TravelEstimateCachePort;
import com.ebim.tms.routing.domain.TravelEstimateRow;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.RoutingPort;
import com.ebim.tms.shared.reference.RoutingSource;
import com.ebim.tms.shared.reference.TravelEstimate;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * The routing chain: cache, then provider, then a local estimate (migration V38).
 *
 * <pre>
 *   ask ──▶ same point? ──▶ 0 km, 0 min, no cache, no provider
 *       ──▶ cache, still fresh? ──▶ serve it
 *       ──▶ provider available? ──▶ ask it, store, serve it
 *       ──▶ local estimate ──▶ store, serve it, marked FALLBACK
 * </pre>
 *
 * <p><b>Never throws for a road it cannot measure.</b> A provider that times out, refuses or blows
 * up is counted and stepped over; a location with no coordinates comes back empty. Routing informs
 * decisions and does not get to stop a planner from making one - ADR-007's rule for positions,
 * applied to distances.
 *
 * <p><b>Every answer is cached, including the fallback.</b> Caching only the good answers would
 * make a night of planning recompute the same straight lines thousands of times, and the row
 * carries its own {@code source} so a later reader can still tell an estimate from a measurement.
 * When a real provider is configured, the estimates expire and are replaced by real ones without
 * anything having to purge them.
 *
 * <p><b>Except inside a read-only transaction, which reads the cache and never writes it.</b> See
 * {@link #store} for why, and for the two alternatives that were rejected.
 *
 * <p><b>A large matrix takes a bulk path</b> (ADR-034 scale addendum): above
 * {@code tms.routing.matrix-bulk-threshold} legs the cache is read and written in whole blocks
 * ({@link TravelEstimateBulkCachePort}), the provider is asked in blocks of origins, and - with no road
 * provider configured - nothing touches the database at all, because the local estimate is cheaper
 * to compute than to read back. See {@link #resolveInBulk}.
 *
 * <p><b>Two instances racing to cache the same leg is not an error.</b> Both computed the same
 * number; the loser's insert hits {@code uq_travel_estimate_leg} and is answered from the winner's
 * row. That is the same treatment {@code TripAssignmentService} gives its own unique-index race,
 * except that here the outcome is not even a conflict for the caller to see.
 */
@Service
public class RoutingService implements RoutingPort {

    private static final Logger log = LoggerFactory.getLogger(RoutingService.class);

    private static final String LOOKUP_METRIC = "tms.routing.lookups";
    private static final String PROVIDER_METRIC = "tms.routing.provider.calls";
    private static final String PROVIDER_TIMER = "tms.routing.provider.duration";
    private static final String MATRIX_TIMER = "tms.routing.matrix.duration";
    private static final String MATRIX_PROVIDER_TIMER = "tms.routing.provider.matrix.duration";

    private final TravelEstimateCachePort cache;
    private final TravelEstimateBulkCachePort bulkStore;
    private final List<RoutingProviderPort> adapters;
    private final FallbackRoutingProviderPort fallback;
    private final RoutingProperties properties;
    private final MeterRegistry meterRegistry;
    private final Clock clock;

    public RoutingService(TravelEstimateCachePort cache, TravelEstimateBulkCachePort bulkStore,
            List<RoutingProviderPort> adapters, FallbackRoutingProviderPort fallback, RoutingProperties properties,
            MeterRegistry meterRegistry, Clock clock) {
        this.cache = cache;
        this.bulkStore = bulkStore;
        // Everything except the fallback, in declaration order. The fallback is held separately and
        // consulted last: it always answers, so leaving it in the list would make every adapter
        // after it unreachable, and its position would depend on bean ordering rather than on the
        // rule that it is the answer of last resort.
        this.adapters = adapters.stream().filter(adapter -> adapter != fallback).toList();
        this.fallback = fallback;
        this.properties = properties;
        this.meterRegistry = meterRegistry;
        this.clock = clock;
    }

    @Override
    @Transactional
    public Optional<TravelEstimate> estimate(UUID companyId, GeoPoint origin, GeoPoint destination) {
        if (origin == null || destination == null) {
            // Master data being incomplete, not a failure. Counted so that "why is planning
            // ignoring distance tonight" has an answer that is not a guess.
            count(LOOKUP_METRIC, "unknown");
            return Optional.empty();
        }
        if (origin.sameAs(destination)) {
            // Not cached and not asked about: a point is zero from itself in every provider, and a
            // row per stop-against-itself would be the largest and least useful part of the table.
            count(LOOKUP_METRIC, "same-point");
            return Optional.of(TravelEstimate.computed(BigDecimal.ZERO.setScale(3), Duration.ZERO,
                    fallback.name(), RoutingSource.FALLBACK, now()));
        }
        return Optional.of(resolve(companyId, origin, destination));
    }

    /**
     * The legs of one run in one cache read (workstream E2). Hits are exactly what {@link #estimate}
     * returns from the cache; a miss is computed and stored as {@link #estimate} would (the store is
     * skipped in a read-only transaction, as it always was), without a second read per leg.
     */
    @Override
    @Transactional
    public Map<Leg, TravelEstimate> legs(UUID companyId, List<Leg> legs) {
        Map<Leg, TravelEstimate> answers = new LinkedHashMap<>();
        if (legs.isEmpty()) {
            return answers;
        }
        RoutingProviderPort provider = firstAvailableAdapter();
        String providerName = provider == null ? fallback.name() : provider.name();
        OffsetDateTime now = now();
        List<Leg> distinct = new ArrayList<>(new LinkedHashSet<>(legs));
        Map<Leg, TravelEstimate> cached = bulkStore.findFresh(companyId, providerName,
                distinct.stream().filter(leg -> !leg.origin().sameAs(leg.destination())).toList(), now);
        for (Leg leg : distinct) {
            if (leg.origin().sameAs(leg.destination())) {
                count(LOOKUP_METRIC, "same-point");
                answers.put(leg, TravelEstimate.computed(BigDecimal.ZERO.setScale(3), Duration.ZERO,
                        fallback.name(), RoutingSource.FALLBACK, now));
                continue;
            }
            TravelEstimate hit = cached.get(leg);
            if (hit != null) {
                count(LOOKUP_METRIC, "hit");
                answers.put(leg, hit);
                continue;
            }
            count(LOOKUP_METRIC, "miss");
            TravelEstimate computed = atStoredPrecision(compute(provider, leg.origin(), leg.destination()));
            store(companyId, leg.origin(), leg.destination(), computed, null, providerName, now);
            answers.put(leg, computed);
        }
        return answers;
    }

    /** The local geodesic estimate, never cached and never sent to a vendor (ADR-033). */
    @Override
    public Optional<TravelEstimate> quickEstimate(GeoPoint origin, GeoPoint destination) {
        if (origin == null || destination == null) {
            return Optional.empty();
        }
        count(LOOKUP_METRIC, "quick");
        return fallback.estimate(origin, destination);
    }

    /**
     * Every distinct off-diagonal pair: the first {@code matrixLimit} through the cache and the
     * provider, any beyond it as the local estimate.
     *
     * <p><b>A request larger than the budget is answered in full, never refused and never cut.</b>
     * This method once threw above {@code matrixLimit}, which contradicted {@link RoutingPort}'s own
     * contract ("never throws for a road it cannot measure"); it then answered the first
     * {@code matrixLimit} legs and left the rest absent. That was honest but useless at scale:
     * {@code AutoPlanningService} discards a partial matrix (an absent leg reads as zero km), so a
     * day of more than about fifty located places was planned <em>without any distances</em> - a
     * silent loss nobody on the board could see. Since the ADR-034 scale addendum the legs beyond
     * the budget are the local geodesic estimate: never cached, never sent to a vendor, stamped
     * {@link RoutingSource#FALLBACK} so every screen still says "estimated", and counted
     * ({@code tms.routing.lookups{outcome=over-budget-estimated}}). The budget still bounds what one
     * call may cost in cache rows and provider requests; it no longer decides whether a leg has a
     * distance at all.
     *
     * <p>Which legs get the budget is the caller's own order ({@link #distinctLegs} keeps it), so
     * the split is reproducible - and for an N x N it is the origin's whole row first, which is the
     * half a caller sequencing from an origin needs most.
     */
    @Override
    @Transactional
    public Map<Leg, TravelEstimate> matrix(UUID companyId, List<GeoPoint> origins, List<GeoPoint> destinations) {
        Timer.Sample sample = Timer.start(meterRegistry);
        try {
            List<Leg> asked = List.copyOf(distinctLegs(origins, destinations));
            int budget = properties.matrixLimit();
            List<Leg> beyond = List.of();
            if (asked.size() > budget) {
                count(LOOKUP_METRIC, "over-budget");
                log.warn("Routing was asked for {} legs, over the configured budget of {}; the first {} go"
                        + " through the cache and the provider, the other {} are local estimates (FALLBACK).",
                        asked.size(), budget, budget, asked.size() - budget);
                beyond = asked.subList(budget, asked.size());
                asked = asked.subList(0, budget);
            }

            Map<Leg, TravelEstimate> answers = asked.size() > properties.matrixBulkThreshold()
                    ? resolveInBulk(companyId, asked)
                    : resolveAll(companyId, asked);
            if (!beyond.isEmpty()) {
                OffsetDateTime stamp = now();
                for (Leg leg : beyond) {
                    answers.put(leg, uncachedEstimate(leg, stamp));
                }
                count(LOOKUP_METRIC, "over-budget-estimated", beyond.size());
            }
            return answers;
        } finally {
            sample.stop(Timer.builder(MATRIX_TIMER)
                    .description("Time to answer one routing matrix, cache reads and provider calls included")
                    .register(meterRegistry));
        }
    }

    /**
     * The distinct ordered pairs a matrix actually needs.
     *
     * <p>Collapses duplicates - an N x N over a stop list that visits the same destination twice
     * asks about that road once - and drops the diagonal, which {@link #estimate} answers without
     * touching anything. A {@link LinkedHashSet} so the order is the caller's, which makes a failure
     * reproducible.
     */
    private static Set<Leg> distinctLegs(List<GeoPoint> origins, List<GeoPoint> destinations) {
        Set<Leg> legs = new LinkedHashSet<>();
        for (GeoPoint origin : origins) {
            if (origin == null) {
                continue;
            }
            for (GeoPoint destination : destinations) {
                if (destination != null && !origin.sameAs(destination)) {
                    legs.add(new Leg(origin, destination));
                }
            }
        }
        return legs;
    }

    /**
     * The matrix's own chain (ADR-010 addendum): every leg read from the cache, the misses asked of
     * the provider in <em>one</em> table request, and whatever the provider could not answer
     * estimated locally - each leg exactly as {@link #resolve} would have answered it, only batched.
     *
     * <p>Leg by leg, a 50-stop matrix against a road service was 2450 HTTP round trips; as a table
     * it is one (or a handful, when the server caps the table size and the adapter chunks it). With
     * no provider configured nothing changes: every miss is the local estimate, as before.
     */
    private Map<Leg, TravelEstimate> resolveAll(UUID companyId, List<Leg> asked) {
        RoutingProviderPort provider = firstAvailableAdapter();
        String providerName = provider == null ? fallback.name() : provider.name();
        OffsetDateTime now = now();

        Map<Leg, TravelEstimate> answers = new LinkedHashMap<>();
        // LinkedHashMap rather than Map.of/HashMap: the value is the expired row, or null for a miss.
        Map<Leg, TravelEstimateRow> misses = new LinkedHashMap<>();
        for (Leg leg : asked) {
            Optional<TravelEstimateRow> cached = cache.findLeg(companyId, providerName,
                    leg.origin().latitude(), leg.origin().longitude(),
                    leg.destination().latitude(), leg.destination().longitude());
            if (cached.isPresent() && cached.get().isFreshAt(now)) {
                count(LOOKUP_METRIC, "hit");
                answers.put(leg, cached.get().toEstimate());
            } else {
                count(LOOKUP_METRIC, cached.isPresent() ? "expired" : "miss");
                misses.put(leg, cached.orElse(null));
            }
        }

        if (!misses.isEmpty()) {
            Map<Leg, TravelEstimate> measured = provider == null ? Map.of() : askMatrix(provider, misses.keySet());
            for (Map.Entry<Leg, TravelEstimateRow> miss : misses.entrySet()) {
                Leg leg = miss.getKey();
                TravelEstimate answer = measured.get(leg);
                TravelEstimate computed = atStoredPrecision(
                        answer != null ? answer : localEstimate(leg.origin(), leg.destination()));
                store(companyId, leg.origin(), leg.destination(), computed, miss.getValue(), providerName, now);
                answers.put(leg, computed);
            }
        }

        // The caller's order, whichever path answered each leg.
        Map<Leg, TravelEstimate> ordered = new LinkedHashMap<>();
        for (Leg leg : asked) {
            TravelEstimate answer = answers.get(leg);
            if (answer != null) {
                ordered.put(leg, answer);
            }
        }
        return ordered;
    }

    /**
     * The matrix's bulk chain, for a matrix above {@code tms.routing.matrix-bulk-threshold} legs
     * (ADR-034 scale addendum). Same answers as {@link #resolveAll}, different costs:
     *
     * <ul>
     *   <li><b>No road provider configured:</b> every leg is the local estimate, computed in memory,
     *       and nothing is read from or written to {@code tms.travel_estimate}. Reading a cached
     *       straight line back costs more than recomputing it, and storing a quarter of a million
     *       of them per planning day would grow the hottest table in the schema for nothing.</li>
     *   <li><b>A road provider configured:</b> the cache is read in blocks of origins (one statement
     *       per block, nothing left managed in the persistence context), the misses are asked of
     *       the provider in blocks of {@code tms.routing.matrix-chunk-origins} origins - so one
     *       failing block degrades only its own legs to the estimate - and the provider's answers
     *       are stored in one batched upsert. The local estimates that fill whatever the provider
     *       could not answer are <em>not</em> stored here, for the reason above; they are marked
     *       {@link RoutingSource#FALLBACK} like every other estimate.</li>
     * </ul>
     *
     * <p>Inside a read-only transaction nothing is written, exactly as {@link #store} explains.
     */
    private Map<Leg, TravelEstimate> resolveInBulk(UUID companyId, List<Leg> asked) {
        Map<Leg, TravelEstimate> answers = new LinkedHashMap<>(Math.max(16, asked.size() * 4 / 3 + 1));
        RoutingProviderPort provider = firstAvailableAdapter();
        if (provider == null) {
            OffsetDateTime stamp = now();
            for (Leg leg : asked) {
                answers.put(leg, uncachedEstimate(leg, stamp));
            }
            count(LOOKUP_METRIC, "bulk-estimated", asked.size());
            return answers;
        }

        OffsetDateTime now = now();
        Map<Leg, TravelEstimate> cached = bulkStore.findFresh(companyId, provider.name(), asked, now);
        count(LOOKUP_METRIC, "hit", cached.size());
        count(LOOKUP_METRIC, "miss", asked.size() - cached.size());

        // The misses, grouped by origin so each provider request is a block of whole rows.
        Map<GeoPoint, List<Leg>> missesByOrigin = new LinkedHashMap<>();
        for (Leg leg : asked) {
            if (!cached.containsKey(leg)) {
                missesByOrigin.computeIfAbsent(leg.origin(), ignored -> new ArrayList<>()).add(leg);
            }
        }
        Map<Leg, TravelEstimate> measured = new LinkedHashMap<>();
        Set<Leg> block = new LinkedHashSet<>();
        int originsInBlock = 0;
        for (List<Leg> row : missesByOrigin.values()) {
            block.addAll(row);
            if (++originsInBlock == properties.matrixChunkOrigins()) {
                askMatrix(provider, block).forEach((leg, answer) -> measured.put(leg, atStoredPrecision(answer)));
                block = new LinkedHashSet<>();
                originsInBlock = 0;
            }
        }
        if (!block.isEmpty()) {
            askMatrix(provider, block).forEach((leg, answer) -> measured.put(leg, atStoredPrecision(answer)));
        }
        if (!measured.isEmpty()) {
            if (TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
                count(LOOKUP_METRIC, "not-stored-read-only", measured.size());
            } else {
                bulkStore.upsert(companyId, measured, now.plus(properties.cacheTtl()));
            }
        }

        int estimated = 0;
        for (Leg leg : asked) {
            TravelEstimate answer = cached.get(leg);
            if (answer == null) {
                answer = measured.get(leg);
            }
            if (answer == null) {
                answer = uncachedEstimate(leg, now);
                estimated++;
            }
            answers.put(leg, answer);
        }
        count(LOOKUP_METRIC, "bulk-estimated", estimated);
        return answers;
    }

    /**
     * The local estimate for one leg, neither cached nor counted per leg - the bulk paths count in
     * one go - and stamped with the matrix's own instant, so a large matrix does not carry a
     * timestamp per leg.
     */
    private TravelEstimate uncachedEstimate(Leg leg, OffsetDateTime stamp) {
        return fallback.estimateAt(leg.origin(), leg.destination(), stamp);
    }

    /**
     * One table request for the distinct origins and destinations of the missed legs. Returns only
     * the legs that were asked for; anything the provider could not measure is absent. Never throws
     * - the same broad catch as {@link #compute}, for the same reason.
     */
    private Map<Leg, TravelEstimate> askMatrix(RoutingProviderPort provider, Set<Leg> legs) {
        Set<GeoPoint> origins = new LinkedHashSet<>();
        Set<GeoPoint> destinations = new LinkedHashSet<>();
        for (Leg leg : legs) {
            origins.add(leg.origin());
            destinations.add(leg.destination());
        }
        Timer.Sample sample = Timer.start(meterRegistry);
        try {
            Map<Leg, TravelEstimate> table = provider.matrix(List.copyOf(origins), List.copyOf(destinations));
            Map<Leg, TravelEstimate> wanted = new LinkedHashMap<>();
            if (table != null) {
                for (Leg leg : legs) {
                    TravelEstimate answer = table.get(leg);
                    if (answer != null) {
                        wanted.put(leg, answer);
                    }
                }
            }
            count(PROVIDER_METRIC, wanted.isEmpty() ? "empty" : "ok", provider.name());
            return wanted;
        } catch (RuntimeException failed) {
            count(PROVIDER_METRIC, "error", provider.name());
            log.warn("Routing provider {} failed a matrix of {} legs; falling back to local estimates: {}",
                    provider.name(), legs.size(), failed.toString());
            return Map.of();
        } finally {
            sample.stop(Timer.builder(MATRIX_PROVIDER_TIMER)
                    .tag("provider", provider.name())
                    .description("Time a routing provider took to answer one matrix request")
                    .register(meterRegistry));
        }
    }

    /** Cache, then provider, then local estimate. */
    private TravelEstimate resolve(UUID companyId, GeoPoint origin, GeoPoint destination) {
        RoutingProviderPort provider = firstAvailableAdapter();
        String providerName = provider == null ? fallback.name() : provider.name();

        Optional<TravelEstimateRow> cached =
                cache.findLeg(companyId, providerName, origin.latitude(), origin.longitude(),
                        destination.latitude(), destination.longitude());
        OffsetDateTime now = now();

        if (cached.isPresent() && cached.get().isFreshAt(now)) {
            count(LOOKUP_METRIC, "hit");
            return cached.get().toEstimate();
        }
        count(LOOKUP_METRIC, cached.isPresent() ? "expired" : "miss");

        TravelEstimate computed = atStoredPrecision(compute(provider, origin, destination));
        store(companyId, origin, destination, computed, cached.orElse(null), providerName, now);
        return computed;
    }

    /**
     * Asks the provider, and falls back to the local estimate for every way that can go wrong.
     *
     * <p>The {@code catch} is broad on purpose. An adapter is expected to return empty rather than
     * throw, but an adapter is also the part of this most likely to be written by somebody else
     * against a vendor SDK, and a routing library's timeout arriving as an unchecked exception must
     * degrade this call to an estimate rather than fail a planning run. Counted and logged at warn,
     * never silently.
     */
    private TravelEstimate compute(RoutingProviderPort provider, GeoPoint origin, GeoPoint destination) {
        if (provider == null) {
            return localEstimate(origin, destination);
        }

        Timer.Sample sample = Timer.start(meterRegistry);
        try {
            Optional<TravelEstimate> answer = provider.estimate(origin, destination);
            if (answer.isPresent()) {
                count(PROVIDER_METRIC, "ok", provider.name());
                return answer.get();
            }
            count(PROVIDER_METRIC, "empty", provider.name());
        } catch (RuntimeException failed) {
            count(PROVIDER_METRIC, "error", provider.name());
            log.warn("Routing provider {} failed; falling back to a local estimate: {}",
                    provider.name(), failed.toString());
        } finally {
            sample.stop(Timer.builder(PROVIDER_TIMER)
                    .tag("provider", provider.name())
                    .description("Time a routing provider took to answer one leg")
                    .register(meterRegistry));
        }
        return localEstimate(origin, destination);
    }

    /**
     * The clock's now, at the precision {@code tms.travel_estimate} keeps.
     *
     * <p>Every instant this class stamps - a same-point answer, the freshness check, the
     * {@code expires_at} it stores, the eviction cut-off - goes through here, so none of them can
     * carry digits a round trip through {@code timestamptz} would drop. See
     * {@link TravelEstimateRow#STORED_PRECISION}.
     */
    private OffsetDateTime now() {
        return OffsetDateTime.now(clock).truncatedTo(TravelEstimateRow.STORED_PRECISION);
    }

    /**
     * The answer as it will read back from the cache, so a miss and the hit after it agree.
     *
     * <p>The fallback ({@code LocalGeodesicRoutingProvider}) already stamps at stored precision; this is the net
     * for an adapter that does not. A vendor adapter is the part of routing most likely to be
     * written elsewhere, and its {@code calculatedAt} arriving in nanoseconds must not reintroduce a
     * {@code calculatedAt} that changes between the first read and the second. Returns the same
     * instance when there is nothing to cut.
     */
    private static TravelEstimate atStoredPrecision(TravelEstimate estimate) {
        OffsetDateTime stamped = estimate.calculatedAt().truncatedTo(TravelEstimateRow.STORED_PRECISION);
        if (stamped.equals(estimate.calculatedAt())) {
            return estimate;
        }
        return new TravelEstimate(estimate.distanceKm(), estimate.travelDuration(), estimate.provider(),
                estimate.source(), estimate.servedFromCache(), stamped);
    }

    private TravelEstimate localEstimate(GeoPoint origin, GeoPoint destination) {
        count(LOOKUP_METRIC, "fallback");
        return fallback.estimate(origin, destination).orElseThrow(() -> new IllegalStateException(
                "the local estimator must always answer; it needs nothing but the two points"));
    }

    /**
     * Writes the answer into the cache, refreshing an expired row rather than adding a second one.
     *
     * <p>A losing race is caught and ignored: the winner stored the same number, and the caller
     * already has its answer in hand. Turning that into an error would make a cache the one part of
     * the product that fails under load.
     *
     * <p><b>Inside a read-only transaction nothing is written, and the answer is served anyway.</b>
     * {@code estimate} and {@code matrix} are {@code REQUIRED}, so they join whatever transaction
     * the caller holds - and several callers hold a read-only one: {@code AutoPlanningService.preview},
     * which the auto-plan drawer calls every time a planner opens it, and {@code TripService.get},
     * whose detail view measures the trip. With the defaults this project runs on, Spring's
     * {@code HibernateJpaDialect} marks that connection read-only and pgjdbc opens it as
     * {@code BEGIN READ ONLY}. The first cache miss then inserted into it, PostgreSQL refused with
     * {@code 25006}, and the transaction was left aborted ({@code 25P02}) for everything after it:
     * the whole preview failed - on a cold cache only, so it looked intermittent, because any
     * earlier read-write call had already warmed the legs. That is a routing lookup failing a
     * decision, which ADR-010 rules out.
     *
     * <p>Three ways out were weighed:
     *
     * <ol>
     *   <li><b>Catch the error</b> - not a fix. By the time {@code 25006} arrives the transaction is
     *       already aborted, and every statement the preview runs after it fails with
     *       {@code 25P02}.</li>
     *   <li><b>Write the cache in its own {@code REQUIRES_NEW} transaction</b> - rejected. It would
     *       have to live in a separate bean (self-invocation bypasses the proxy), and it asks the pool
     *       for a <em>second</em> connection while the request still holds its first, once per missed
     *       leg of an N x N matrix. Under concurrent planners that is the textbook pool deadlock:
     *       with the production default of twenty connections, twenty previews hold all of them and
     *       each waits for a twenty-first until the pool's timeout fails every one. It also commits
     *       once per leg, and leaves cache rows behind a preview that promises to write nothing.</li>
     *   <li><b>Skip the write when the transaction is read-only</b> - chosen. The number is computed
     *       exactly as before and served; it is simply not remembered. No second connection, no new
     *       failure mode. The cost is that a read-only caller never warms the cache, so a cold leg
     *       is recomputed on every such read until a read-write path (auto-plan apply, a trip
     *       change, an ETA recompute) stores it. With the local estimator that is arithmetic; with a
     *       paid vendor it is a provider call per cold leg per read, which is counted below so it
     *       can be seen rather than guessed.</li>
     * </ol>
     *
     * <p><b>The expired row is left untouched too, not merely unsaved.</b> A row read inside a
     * read-only session is loaded read-only: Hibernate keeps no snapshot of it, so refreshing it and
     * flushing would have been ignored silently rather than refused. Worse, the refreshed instance
     * would have stayed in the persistence context, and a second lookup of the same leg in that
     * transaction would have been handed it as a fresh cache hit - a figure reported as stored that
     * was never stored. Returning before {@link TravelEstimateRow#refresh} is what prevents both.
     *
     * <p>{@link TransactionSynchronizationManager#isCurrentTransactionReadOnly()} describes the
     * physical transaction: a {@code REQUIRED} method joining a read-only one does not clear it, and
     * a call with no transaction at all starts this class's own read-write one, where it is false.
     */
    private void store(UUID companyId, GeoPoint origin, GeoPoint destination, TravelEstimate estimate,
            TravelEstimateRow expired, String lookedUpAs, OffsetDateTime now) {
        if (TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            count(LOOKUP_METRIC, "not-stored-read-only");
            return;
        }
        OffsetDateTime expiresAt = now.plus(properties.cacheTtl());
        TravelEstimateRow existing = rowToRefresh(companyId, origin, destination, estimate, expired, lookedUpAs);
        try {
            if (existing != null) {
                existing.refresh(estimate, expiresAt);
                cache.saveAndFlush(existing);
            } else {
                cache.saveAndFlush(new TravelEstimateRow(companyId, origin, destination, estimate, expiresAt));
            }
        } catch (DataIntegrityViolationException raced) {
            count(LOOKUP_METRIC, "raced");
            log.debug("Another instance cached the same leg first; keeping its row.");
        }
    }

    /**
     * The row this answer belongs in, when one exists.
     *
     * <p>A row's identity includes the provider that <em>produced</em> it. The lookup was made under
     * the provider that <em>would</em> answer, and the two differ when a road provider is configured
     * but could not measure this leg: the answer is then a local estimate and belongs under the
     * local estimator's name. Inserting it blindly the second time that happens would hit
     * {@code uq_travel_estimate_leg} - and inside the caller's transaction PostgreSQL aborts the
     * whole transaction on a unique violation, which is a routing lookup failing a planning run.
     * Looking the right row up first and refreshing it is what keeps "routing never fails a
     * decision" true with a provider that is sometimes down (ADR-010 addendum).
     */
    private TravelEstimateRow rowToRefresh(UUID companyId, GeoPoint origin, GeoPoint destination,
            TravelEstimate estimate, TravelEstimateRow expired, String lookedUpAs) {
        if (expired != null && expired.provider().equals(estimate.provider())) {
            return expired;
        }
        if (estimate.provider().equals(lookedUpAs)) {
            return expired;
        }
        return cache.findLeg(companyId, estimate.provider(), origin.latitude(), origin.longitude(),
                destination.latitude(), destination.longitude()).orElse(null);
    }

    /** The first configured adapter that says it can answer, or {@code null} for none. */
    private RoutingProviderPort firstAvailableAdapter() {
        for (RoutingProviderPort adapter : adapters) {
            if (adapter.isAvailable()) {
                return adapter;
            }
        }
        return null;
    }

    /**
     * Deletes expired rows. Exposed for a scheduled sweep rather than run from here: what the
     * retention period is and who runs it are deployment questions, and a cache that trimmed itself
     * on the read path would charge one unlucky planner for everybody's housekeeping.
     */
    @Transactional
    public int evictExpired() {
        int removed = cache.deleteExpired(now());
        if (removed > 0) {
            log.info("Evicted {} expired routing estimates.", removed);
        }
        return removed;
    }

    private void count(String metric, String outcome) {
        Counter.builder(metric).tag("outcome", outcome).register(meterRegistry).increment();
    }

    private void count(String metric, String outcome, int amount) {
        if (amount > 0) {
            Counter.builder(metric).tag("outcome", outcome).register(meterRegistry).increment(amount);
        }
    }

    private void count(String metric, String outcome, String provider) {
        Counter.builder(metric).tag("outcome", outcome).tag("provider", provider)
                .register(meterRegistry).increment();
    }

    /** The provider that would answer right now, for diagnostics. */
    public String activeProviderName() {
        RoutingProviderPort adapter = firstAvailableAdapter();
        return adapter == null ? fallback.name() : adapter.name();
    }
}
