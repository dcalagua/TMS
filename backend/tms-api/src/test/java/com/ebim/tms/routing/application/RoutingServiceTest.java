package com.ebim.tms.routing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ebim.tms.routing.application.port.RoutingProviderPort;
import com.ebim.tms.routing.application.port.TravelEstimateBulkCachePort;
import com.ebim.tms.routing.application.port.TravelEstimateCachePort;
import com.ebim.tms.routing.domain.TravelEstimateRow;
import com.ebim.tms.routing.infrastructure.LocalGeodesicRoutingProvider;
import com.ebim.tms.shared.reference.GeoPoint;
import com.ebim.tms.shared.reference.RoutingPort;
import com.ebim.tms.shared.reference.RoutingSource;
import com.ebim.tms.shared.reference.TravelEstimate;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The routing chain: cache, provider, fallback (migration V38).
 *
 * <p>No database and no network. The cache is a mock because what is under test is <em>which</em>
 * link answers and what each one costs, not whether JPA can write a row -
 * {@code RoutingApiIntegrationTest} covers that against real PostgreSQL.
 *
 * <p><b>No test here calls a real routing service, and none can.</b> The only adapter that ships
 * needs nothing but two coordinates; the "provider" in these tests is a mock. That is the
 * discipline the brief asks for, and it is structural rather than a convention somebody has to
 * remember: there is no vendor code in the tree to accidentally reach.
 */
class RoutingServiceTest {

    private static final UUID COMPANY = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-08-28T12:00:00Z");

    private static final GeoPoint LIMA = point("-12.046374", "-77.042793");
    private static final GeoPoint CALLAO = point("-12.052780", "-77.132790");
    private static final GeoPoint AREQUIPA = point("-16.409047", "-71.537451");

    private static GeoPoint point(String latitude, String longitude) {
        return new GeoPoint(new BigDecimal(latitude), new BigDecimal(longitude));
    }

    private TravelEstimateCachePort cache;
    private TravelEstimateBulkCachePort bulkStore;
    private MeterRegistry meterRegistry;
    private Clock clock;
    private LocalGeodesicRoutingProvider local;
    private RoutingProperties properties;

    @BeforeEach
    void setUp() {
        cache = mock(TravelEstimateCachePort.class);
        bulkStore = mock(TravelEstimateBulkCachePort.class);
        meterRegistry = new SimpleMeterRegistry();
        clock = Clock.fixed(NOW, ZoneOffset.UTC);
        properties = new RoutingProperties(null, null, null, null, null, null, null, null);
        local = new LocalGeodesicRoutingProvider(properties, clock);
        when(cache.findLeg(any(), any(), any(), any(), any(), any())).thenReturn(Optional.empty());
        when(cache.saveAndFlush(any(TravelEstimateRow.class))).thenAnswer(call -> call.getArgument(0));
    }

    private RoutingService serviceWith(RoutingProviderPort... providers) {
        List<RoutingProviderPort> all = new java.util.ArrayList<>(List.of(providers));
        all.add(local);
        return new RoutingService(cache, bulkStore, all, local, properties, meterRegistry, clock);
    }

    private double counter(String metric, String outcome) {
        var found = meterRegistry.find(metric).tag("outcome", outcome).counter();
        return found == null ? 0 : found.count();
    }

    // --- the trivial cases -----------------------------------------------------------

    @Nested
    @DisplayName("cases that need neither cache nor provider")
    class Trivial {

        @Test
        @DisplayName("a missing coordinate is an unknown distance, not a failure")
        void missingCoordinates() {
            RoutingService service = serviceWith();

            assertThat(service.estimate(COMPANY, null, LIMA)).isEmpty();
            assertThat(service.estimate(COMPANY, LIMA, null)).isEmpty();
            assertThat(service.estimate(COMPANY, null, null)).isEmpty();

            verifyNoInteractions(cache);
            assertThat(counter("tms.routing.lookups", "unknown")).isEqualTo(3);
        }

        @Test
        @DisplayName("a point is zero from itself, and nothing is cached for it")
        void samePoint() {
            RoutingService service = serviceWith();

            TravelEstimate estimate = service.estimate(COMPANY, LIMA, LIMA).orElseThrow();

            assertThat(estimate.distanceKm()).isEqualByComparingTo("0");
            assertThat(estimate.travelDuration()).isZero();
            verifyNoInteractions(cache);
            assertThat(counter("tms.routing.lookups", "same-point")).isEqualTo(1);
        }

        @Test
        @DisplayName("the same point at a different scale is still the same point")
        void samePointDifferentScale() {
            RoutingService service = serviceWith();

            TravelEstimate estimate = service
                    .estimate(COMPANY, LIMA, point("-12.0463740", "-77.0427930")).orElseThrow();

            assertThat(estimate.distanceKm()).isEqualByComparingTo("0");
        }
    }

    // --- the cache -------------------------------------------------------------------

    @Nested
    @DisplayName("the cache")
    class Cache {

        @Test
        @DisplayName("a miss computes, stores, and says it was a miss")
        void miss() {
            RoutingService service = serviceWith();

            TravelEstimate estimate = service.estimate(COMPANY, LIMA, AREQUIPA).orElseThrow();

            assertThat(estimate.source()).isEqualTo(RoutingSource.FALLBACK);
            assertThat(estimate.servedFromCache()).isFalse();
            assertThat(estimate.provider()).isEqualTo(LocalGeodesicRoutingProvider.NAME);
            verify(cache).saveAndFlush(any(TravelEstimateRow.class));
            assertThat(counter("tms.routing.lookups", "miss")).isEqualTo(1);
        }

        @Test
        @DisplayName("a fresh hit is served without computing or storing anything")
        void hit() {
            TravelEstimateRow row = row(LIMA, AREQUIPA, "1000.000", 900, NOW.plusSeconds(3600));
            when(cache.findLeg(any(), any(), any(), any(), any(), any())).thenReturn(Optional.of(row));
            RoutingService service = serviceWith();

            TravelEstimate estimate = service.estimate(COMPANY, LIMA, AREQUIPA).orElseThrow();

            // Served from the cache, and still honest about having been a straight-line estimate:
            // storing a figure must not promote it to a measurement.
            assertThat(estimate.servedFromCache()).isTrue();
            assertThat(estimate.source()).isEqualTo(RoutingSource.FALLBACK);
            assertThat(estimate.isEstimated()).isTrue();
            assertThat(estimate.distanceKm()).isEqualByComparingTo("1000.000");
            assertThat(estimate.travelDuration()).isEqualTo(Duration.ofMinutes(900));
            verify(cache, never()).saveAndFlush(any(TravelEstimateRow.class));
            assertThat(counter("tms.routing.lookups", "hit")).isEqualTo(1);
        }

        @Test
        @DisplayName("an expired row is refreshed in place, not duplicated")
        void expired() {
            TravelEstimateRow stale = row(LIMA, AREQUIPA, "1000.000", 900, NOW.minusSeconds(1));
            when(cache.findLeg(any(), any(), any(), any(), any(), any())).thenReturn(Optional.of(stale));
            RoutingService service = serviceWith();

            TravelEstimate estimate = service.estimate(COMPANY, LIMA, AREQUIPA).orElseThrow();

            assertThat(estimate.source()).isEqualTo(RoutingSource.FALLBACK);
            ArgumentCaptor<TravelEstimateRow> saved = ArgumentCaptor.forClass(TravelEstimateRow.class);
            verify(cache).saveAndFlush(saved.capture());
            // The same row object, refreshed - a second row for the same leg could not be inserted
            // anyway (uq_travel_estimate_leg), and trying would be a caught race rather than a save.
            assertThat(saved.getValue()).isSameAs(stale);
            assertThat(saved.getValue().expiresAt()).isAfter(OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC));
            assertThat(counter("tms.routing.lookups", "expired")).isEqualTo(1);
        }

        @Test
        @DisplayName("losing a race to cache the same leg is not an error for the caller")
        void racedInsertIsAbsorbed() {
            when(cache.saveAndFlush(any(TravelEstimateRow.class)))
                    .thenThrow(new DataIntegrityViolationException("uq_travel_estimate_leg"));
            RoutingService service = serviceWith();

            TravelEstimate estimate = service.estimate(COMPANY, LIMA, AREQUIPA).orElseThrow();

            assertThat(estimate.distanceKm()).isGreaterThan(BigDecimal.ZERO);
            assertThat(counter("tms.routing.lookups", "raced")).isEqualTo(1);
        }

        @Test
        @DisplayName("the cache is asked with the company that asked, never a shared key")
        void cacheIsCompanyScoped() {
            RoutingService service = serviceWith();
            UUID otherCompany = UUID.randomUUID();

            service.estimate(COMPANY, LIMA, AREQUIPA);
            service.estimate(otherCompany, LIMA, AREQUIPA);

            verify(cache).findLeg(org.mockito.ArgumentMatchers.eq(COMPANY), any(), any(), any(), any(), any());
            verify(cache).findLeg(org.mockito.ArgumentMatchers.eq(otherCompany), any(), any(), any(), any(), any());
        }
    }

    // --- timestamp precision ---------------------------------------------------------

    /**
     * What a miss returns must be what the following hit returns. {@code tms.travel_estimate} keeps
     * microseconds and the JVM clock does not, so an instant stamped at full clock precision came back
     * truncated from the cache. {@code RoutingServiceIntegrationTest.cacheRoundTrip} caught it against
     * real PostgreSQL, but only whenever the real clock happened to tick below a microsecond; a clock
     * pinned to nanoseconds makes the case deterministic.
     */
    @Nested
    @DisplayName("timestamp precision")
    class TimestampPrecision {

        private final Instant withNanos = NOW.plusNanos(123_456_789);

        private RoutingService serviceAt(Instant instant, RoutingProviderPort... providers) {
            clock = Clock.fixed(instant, ZoneOffset.UTC);
            local = new LocalGeodesicRoutingProvider(properties, clock);
            return serviceWith(providers);
        }

        private TravelEstimateRow stored() {
            ArgumentCaptor<TravelEstimateRow> saved = ArgumentCaptor.forClass(TravelEstimateRow.class);
            verify(cache).saveAndFlush(saved.capture());
            return saved.getValue();
        }

        @Test
        @DisplayName("a local estimate returns exactly the instants it stores, at microsecond precision")
        void localEstimateMatchesStoredRow() {
            RoutingService service = serviceAt(withNanos);

            TravelEstimate miss = service.estimate(COMPANY, LIMA, AREQUIPA).orElseThrow();

            OffsetDateTime expected = OffsetDateTime.ofInstant(Instant.parse("2026-08-28T12:00:00.123456Z"),
                    ZoneOffset.UTC);
            assertThat(miss.calculatedAt()).isEqualTo(expected);
            TravelEstimateRow row = stored();
            assertThat(row.toEstimate().calculatedAt()).isEqualTo(miss.calculatedAt());
            assertThat(row.expiresAt().getNano() % 1_000).isZero();
        }

        @Test
        @DisplayName("a provider stamping nanoseconds is cut to the stored precision before it is served")
        void providerNanosecondsAreCut() {
            OffsetDateTime vendorStamp = OffsetDateTime.ofInstant(withNanos, ZoneOffset.UTC);
            RoutingProviderPort vendor = adapter("VENDOR_X", true,
                    Optional.of(TravelEstimate.computed(new BigDecimal("42.500"), Duration.ofMinutes(55),
                            "VENDOR_X", RoutingSource.PROVIDER, vendorStamp)));
            RoutingService service = serviceAt(NOW, vendor);

            TravelEstimate miss = service.estimate(COMPANY, LIMA, CALLAO).orElseThrow();

            assertThat(miss.calculatedAt()).isEqualTo(vendorStamp.truncatedTo(TravelEstimateRow.STORED_PRECISION));
            assertThat(miss.source()).isEqualTo(RoutingSource.PROVIDER);
            assertThat(miss.servedFromCache()).isFalse();
            assertThat(stored().toEstimate().calculatedAt()).isEqualTo(miss.calculatedAt());
        }
    }

    // --- providers -------------------------------------------------------------------

    @Nested
    @DisplayName("the provider chain")
    class Providers {

        @Test
        @DisplayName("with no provider configured, the local estimate is the whole of routing")
        void noProvider() {
            RoutingService service = serviceWith();

            TravelEstimate estimate = service.estimate(COMPANY, LIMA, CALLAO).orElseThrow();

            assertThat(estimate.source()).isEqualTo(RoutingSource.FALLBACK);
            assertThat(estimate.isEstimated()).isTrue();
            assertThat(service.activeProviderName()).isEqualTo(LocalGeodesicRoutingProvider.NAME);
        }

        @Test
        @DisplayName("an available provider answers and its number is what is served and stored")
        void providerAnswers() {
            RoutingProviderPort vendor = adapter("VENDOR_X", true,
                    Optional.of(TravelEstimate.computed(new BigDecimal("42.500"), Duration.ofMinutes(55),
                            "VENDOR_X", RoutingSource.PROVIDER, OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC))));
            RoutingService service = serviceWith(vendor);

            TravelEstimate estimate = service.estimate(COMPANY, LIMA, CALLAO).orElseThrow();

            assertThat(estimate.source()).isEqualTo(RoutingSource.PROVIDER);
            assertThat(estimate.distanceKm()).isEqualByComparingTo("42.500");
            assertThat(estimate.provider()).isEqualTo("VENDOR_X");
            assertThat(counter("tms.routing.provider.calls", "ok")).isEqualTo(1);
        }

        @Test
        @DisplayName("an unavailable provider is skipped without being called")
        void unavailableProviderIsNotCalled() {
            RoutingProviderPort vendor = adapter("VENDOR_X", false, Optional.empty());
            RoutingService service = serviceWith(vendor);

            TravelEstimate estimate = service.estimate(COMPANY, LIMA, CALLAO).orElseThrow();

            assertThat(estimate.source()).isEqualTo(RoutingSource.FALLBACK);
            verify(vendor, never()).estimate(any(), any());
        }

        @Test
        @DisplayName("a provider that returns nothing degrades to the local estimate")
        void providerReturnsEmpty() {
            RoutingProviderPort vendor = adapter("VENDOR_X", true, Optional.empty());
            RoutingService service = serviceWith(vendor);

            TravelEstimate estimate = service.estimate(COMPANY, LIMA, CALLAO).orElseThrow();

            assertThat(estimate.source()).isEqualTo(RoutingSource.FALLBACK);
            assertThat(counter("tms.routing.provider.calls", "empty")).isEqualTo(1);
        }

        /**
         * The case the whole fallback exists for: a timeout arriving as an unchecked exception from
         * somebody else's SDK must degrade a distance, never fail a planning run.
         */
        @Test
        @DisplayName("a provider that times out degrades to the local estimate and is counted")
        void providerTimesOut() {
            RoutingProviderPort vendor = mock(RoutingProviderPort.class);
            when(vendor.name()).thenReturn("VENDOR_X");
            when(vendor.isAvailable()).thenReturn(true);
            when(vendor.estimate(any(), any()))
                    .thenThrow(new IllegalStateException("read timed out after 5000ms"));
            RoutingService service = serviceWith(vendor);

            TravelEstimate estimate = service.estimate(COMPANY, LIMA, CALLAO).orElseThrow();

            assertThat(estimate.source()).isEqualTo(RoutingSource.FALLBACK);
            assertThat(estimate.distanceKm()).isGreaterThan(BigDecimal.ZERO);
            assertThat(counter("tms.routing.provider.calls", "error")).isEqualTo(1);
        }

        @Test
        @DisplayName("the first available provider wins; later ones are not consulted")
        void firstAvailableWins() {
            RoutingProviderPort down = adapter("VENDOR_DOWN", false, Optional.empty());
            RoutingProviderPort up = adapter("VENDOR_UP", true,
                    Optional.of(TravelEstimate.computed(new BigDecimal("10.000"), Duration.ofMinutes(20),
                            "VENDOR_UP", RoutingSource.PROVIDER, OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC))));
            RoutingProviderPort never = adapter("VENDOR_NEVER", true, Optional.empty());
            RoutingService service = serviceWith(down, up, never);

            assertThat(service.estimate(COMPANY, LIMA, CALLAO).orElseThrow().provider()).isEqualTo("VENDOR_UP");
            verify(never, never()).estimate(any(), any());
        }

        /**
         * The cache key includes the provider, so switching routers does not silently serve the old
         * one's numbers - and comparing the two is how anybody justifies paying for a real one.
         */
        @Test
        @DisplayName("the cache is keyed on the provider that would answer")
        void cacheIsKeyedOnProvider() {
            RoutingProviderPort vendor = adapter("VENDOR_X", true, Optional.empty());
            RoutingService service = serviceWith(vendor);

            service.estimate(COMPANY, LIMA, CALLAO);

            verify(cache).findLeg(any(), org.mockito.ArgumentMatchers.eq("VENDOR_X"),
                    any(), any(), any(), any());
        }
    }

    // --- the matrix ------------------------------------------------------------------

    @Nested
    @DisplayName("the matrix")
    class Matrix {

        @Test
        @DisplayName("N x N answers every off-diagonal pair")
        void nByN() {
            RoutingService service = serviceWith();
            List<GeoPoint> points = List.of(LIMA, CALLAO, AREQUIPA);

            Map<RoutingPort.Leg, TravelEstimate> answers = service.matrix(COMPANY, points, points);

            // 3 x 3 minus the diagonal: the diagonal is answered without touching cache or provider.
            assertThat(answers).hasSize(6);
            assertThat(answers).containsKey(new RoutingPort.Leg(LIMA, AREQUIPA));
            assertThat(answers).containsKey(new RoutingPort.Leg(AREQUIPA, LIMA));
        }

        @Test
        @DisplayName("both directions are asked about separately: a road is not assumed symmetric")
        void directional() {
            RoutingService service = serviceWith();

            Map<RoutingPort.Leg, TravelEstimate> answers =
                    service.matrix(COMPANY, List.of(LIMA), List.of(CALLAO));
            Map<RoutingPort.Leg, TravelEstimate> reverse =
                    service.matrix(COMPANY, List.of(CALLAO), List.of(LIMA));

            assertThat(answers).containsOnlyKeys(new RoutingPort.Leg(LIMA, CALLAO));
            assertThat(reverse).containsOnlyKeys(new RoutingPort.Leg(CALLAO, LIMA));
        }

        @Test
        @DisplayName("a repeated point costs one lookup, not two")
        void deduplicates() {
            RoutingService service = serviceWith();

            service.matrix(COMPANY, List.of(LIMA, LIMA), List.of(CALLAO));

            verify(cache, times(1)).findLeg(any(), any(), any(), any(), any(), any());
        }

        @Test
        @DisplayName("a point with no coordinates is skipped rather than failing the matrix")
        void nullPointsAreSkipped() {
            RoutingService service = serviceWith();
            List<GeoPoint> origins = java.util.Arrays.asList(LIMA, null);

            Map<RoutingPort.Leg, TravelEstimate> answers = service.matrix(COMPANY, origins, List.of(CALLAO));

            assertThat(answers).hasSize(1);
        }

        @Test
        @DisplayName("an empty request asks nothing and answers nothing")
        void empty() {
            RoutingService service = serviceWith();

            assertThat(service.matrix(COMPANY, List.of(), List.of(LIMA))).isEmpty();
            verifyNoInteractions(cache);
        }

        /**
         * The regression this pair exists for.
         *
         * <p>{@code matrix} used to throw {@link IllegalArgumentException} above the budget, which
         * contradicted {@code RoutingPort}'s own "never throws" contract and ADR-010's "routing
         * never fails a decision". It then answered the budget and left the rest absent - which
         * {@code AutoPlanningService} had to discard, so a day of more than ~50 located places was
         * planned without distances. Since the ADR-034 scale addendum the legs beyond the budget are
         * the local estimate: uncached, never sent to a provider, and marked FALLBACK.
         */
        @Test
        @DisplayName("a matrix beyond the budget is answered in full: the budget via the cache, the rest estimated")
        void overBudgetIsAnsweredInFull() {
            RoutingService service = overBudget();

            Map<RoutingPort.Leg, TravelEstimate> answers =
                    service.matrix(COMPANY, List.of(LIMA, CALLAO, AREQUIPA), List.of(LIMA, CALLAO, AREQUIPA));

            // Six off-diagonal pairs wanted, a budget of two: all six answered; only two touched the
            // cache, and the four beyond it are estimates nobody stored.
            assertThat(answers).hasSize(6);
            assertThat(answers.values()).allMatch(TravelEstimate::isEstimated);
            assertThat(counter("tms.routing.lookups", "over-budget")).isEqualTo(1);
            assertThat(counter("tms.routing.lookups", "over-budget-estimated")).isEqualTo(4);
            verify(cache, times(2)).findLeg(any(), any(), any(), any(), any(), any());
            verify(cache, times(2)).saveAndFlush(any(TravelEstimateRow.class));
        }

        @Test
        @DisplayName("the legs that get the budget are the caller's first ones, the same ones twice")
        void budgetSplitIsReproducibleAndKeepsTheOriginRow() {
            List<GeoPoint> points = List.of(LIMA, CALLAO, AREQUIPA);

            overBudget().matrix(COMPANY, points, points);

            // The caller's own order, so the split is reproducible rather than whatever a hash
            // iteration yielded - and for an N x N the budget goes to the first point's whole row,
            // which is the half a caller sequencing from an origin needs most.
            ArgumentCaptor<java.math.BigDecimal> destinationLat = ArgumentCaptor.forClass(java.math.BigDecimal.class);
            verify(cache, times(2)).findLeg(any(), any(), any(), any(), destinationLat.capture(), any());
            assertThat(destinationLat.getAllValues()).containsExactly(CALLAO.latitude(), AREQUIPA.latitude());
        }

        /** A service whose budget two points already exceed. */
        private RoutingService overBudget() {
            RoutingProperties tiny = new RoutingProperties(null, null, null, null, null, 2, null, null);
            return new RoutingService(cache, bulkStore, List.of(local), local, tiny, meterRegistry, clock);
        }
    }

    // --- read-only transactions --------------------------------------------------------

    /**
     * RC-1: {@code AutoPlanningService.preview} is {@code @Transactional(readOnly = true)}, routing's
     * {@code REQUIRED} methods join it, and PostgreSQL refuses an insert into a {@code READ ONLY}
     * transaction with {@code 25006} - which then aborts the preview. The cache must be read and
     * never written there, and the answer must not suffer for it.
     *
     * <p>The transaction is real Spring transaction machinery - {@link TransactionTemplate} over a
     * resourceless manager - rather than a flag set by hand, so what is proven is the case that
     * failed: a read-only outer transaction, joined by a {@code REQUIRED} one that does not itself
     * say read-only, exactly as {@code RoutingService}'s own annotation joins {@code preview}.
     */
    @Nested
    @DisplayName("inside a read-only transaction")
    class ReadOnlyTransaction {

        private final ResourcelessTransactionManager transactions = new ResourcelessTransactionManager();

        /** Runs {@code work} the way a proxied {@code @Transactional} routing call runs inside {@code preview}. */
        private <T> T joiningReadOnly(Supplier<T> work) {
            TransactionTemplate preview = new TransactionTemplate(transactions);
            preview.setReadOnly(true);
            TransactionTemplate routing = new TransactionTemplate(transactions);
            return preview.execute(outer -> routing.execute(joined -> {
                assertThat(joined.isNewTransaction()).as("routing joins the caller's transaction").isFalse();
                return work.get();
            }));
        }

        @Test
        @DisplayName("a miss is computed and served, and nothing is written to the cache")
        void missIsServedAndNotStored() {
            RoutingService service = serviceWith();
            TravelEstimate expected = local.estimate(LIMA, AREQUIPA).orElseThrow();

            TravelEstimate estimate = joiningReadOnly(() -> service.estimate(COMPANY, LIMA, AREQUIPA)).orElseThrow();

            assertThat(estimate.distanceKm()).isEqualByComparingTo(expected.distanceKm());
            assertThat(estimate.travelDuration()).isEqualTo(expected.travelDuration());
            assertThat(estimate.source()).isEqualTo(RoutingSource.FALLBACK);
            assertThat(estimate.servedFromCache()).isFalse();
            // Still read: a warm cache is still worth using on a read-only path.
            verify(cache).findLeg(any(), any(), any(), any(), any(), any());
            verifyNoWrites();
            assertThat(counter("tms.routing.lookups", "miss")).isEqualTo(1);
            assertThat(counter("tms.routing.lookups", "not-stored-read-only")).isEqualTo(1);
        }

        @Test
        @DisplayName("a whole matrix over cold legs is answered in full with no write")
        void matrixIsAnsweredWithoutWriting() {
            RoutingService service = serviceWith();
            List<GeoPoint> points = List.of(LIMA, CALLAO, AREQUIPA);

            Map<RoutingPort.Leg, TravelEstimate> answers =
                    joiningReadOnly(() -> service.matrix(COMPANY, points, points));

            // A complete answer - AutoPlanningService discards a partial one, so a matrix that
            // dropped the legs it could not store would silently plan the day without distances.
            assertThat(answers).hasSize(6);
            assertThat(answers.get(new RoutingPort.Leg(LIMA, AREQUIPA)).distanceKm())
                    .isEqualByComparingTo(local.estimate(LIMA, AREQUIPA).orElseThrow().distanceKm());
            verifyNoWrites();
            assertThat(counter("tms.routing.lookups", "not-stored-read-only")).isEqualTo(6);
        }

        /**
         * The quieter variant: in a read-only Hibernate session the loaded row carries no snapshot,
         * so refreshing it and flushing is ignored rather than refused - and the mutated instance
         * would linger in the persistence context as a "fresh" row that was never stored.
         */
        @Test
        @DisplayName("an expired row is neither refreshed nor saved, and the recomputed figure is served")
        void expiredRowIsLeftUntouched() {
            TravelEstimateRow stale = row(LIMA, AREQUIPA, "1000.000", 900, NOW.minusSeconds(1));
            OffsetDateTime staleExpiry = stale.expiresAt();
            when(cache.findLeg(any(), any(), any(), any(), any(), any())).thenReturn(Optional.of(stale));
            RoutingService service = serviceWith();

            TravelEstimate estimate = joiningReadOnly(() -> service.estimate(COMPANY, LIMA, AREQUIPA)).orElseThrow();

            assertThat(estimate.servedFromCache()).isFalse();
            assertThat(estimate.distanceKm())
                    .isEqualByComparingTo(local.estimate(LIMA, AREQUIPA).orElseThrow().distanceKm())
                    .isNotEqualByComparingTo(new BigDecimal("1000.000"));
            assertThat(stale.expiresAt()).isEqualTo(staleExpiry);
            assertThat(stale.isFreshAt(OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC))).isFalse();
            verifyNoWrites();
            assertThat(counter("tms.routing.lookups", "expired")).isEqualTo(1);
        }

        @Test
        @DisplayName("a fresh hit is still served from the cache")
        void hitIsStillServed() {
            TravelEstimateRow row = row(LIMA, AREQUIPA, "1000.000", 900, NOW.plusSeconds(3600));
            when(cache.findLeg(any(), any(), any(), any(), any(), any())).thenReturn(Optional.of(row));
            RoutingService service = serviceWith();

            TravelEstimate estimate = joiningReadOnly(() -> service.estimate(COMPANY, LIMA, AREQUIPA)).orElseThrow();

            assertThat(estimate.servedFromCache()).isTrue();
            assertThat(estimate.distanceKm()).isEqualByComparingTo("1000.000");
            verifyNoWrites();
        }

        /** The guard must describe the transaction, not stick to the thread once one has been read-only. */
        @Test
        @DisplayName("a read-write transaction after a read-only one stores again")
        void readWriteStillStores() {
            RoutingService service = serviceWith();
            joiningReadOnly(() -> service.estimate(COMPANY, LIMA, AREQUIPA));

            TransactionTemplate readWrite = new TransactionTemplate(transactions);
            readWrite.execute(status -> service.estimate(COMPANY, LIMA, CALLAO));

            verify(cache, times(1)).saveAndFlush(any(TravelEstimateRow.class));
            assertThat(counter("tms.routing.lookups", "not-stored-read-only")).isEqualTo(1);
        }

        private void verifyNoWrites() {
            // The two ports offer one write each: the row path and the bulk upsert.
            verify(cache, never()).saveAndFlush(any());
            verify(bulkStore, never()).upsert(any(), any(), any());
        }
    }

    /**
     * Just enough of a transaction manager for Spring's synchronization - and so its read-only
     * flag - to behave as it does in production: a transaction begun here is visible to a nested
     * {@code REQUIRED} one, which joins it instead of starting its own.
     */
    private static final class ResourcelessTransactionManager extends AbstractPlatformTransactionManager {

        private final ThreadLocal<Boolean> active = ThreadLocal.withInitial(() -> false);

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected boolean isExistingTransaction(Object transaction) {
            return active.get();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            active.set(true);
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            // nothing to commit
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            // nothing to roll back
        }

        @Override
        protected void doCleanupAfterCompletion(Object transaction) {
            active.set(false);
        }
    }

    // --- a road provider behind the matrix (ADR-010 addendum) -----------------------

    @Nested
    @DisplayName("the matrix with a road provider")
    class RoadMatrix {

        private TravelEstimate road(String km, int minutes) {
            return TravelEstimate.computed(new BigDecimal(km), Duration.ofMinutes(minutes), "OSRM_DRIVING",
                    RoutingSource.PROVIDER, OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC));
        }

        @Test
        @DisplayName("the misses are asked of the provider in one table request, not leg by leg")
        void oneTableRequest() {
            RoutingProviderPort osrm = adapter("OSRM_DRIVING", true, Optional.empty());
            when(osrm.matrix(any(), any())).thenReturn(Map.of(
                    new RoutingPort.Leg(LIMA, CALLAO), road("11.200", 24),
                    new RoutingPort.Leg(CALLAO, LIMA), road("11.900", 26)));
            RoutingService service = serviceWith(osrm);

            Map<RoutingPort.Leg, TravelEstimate> answers =
                    service.matrix(COMPANY, List.of(LIMA, CALLAO), List.of(LIMA, CALLAO));

            verify(osrm, times(1)).matrix(any(), any());
            verify(osrm, never()).estimate(any(), any());
            assertThat(answers).hasSize(2);
            assertThat(answers.values()).allSatisfy(answer -> {
                assertThat(answer.source()).isEqualTo(RoutingSource.PROVIDER);
                assertThat(answer.isEstimated()).isFalse();
            });
            assertThat(answers.get(new RoutingPort.Leg(LIMA, CALLAO)).distanceKm()).isEqualByComparingTo("11.200");
            verify(cache, times(2)).saveAndFlush(any(TravelEstimateRow.class));
        }

        @Test
        @DisplayName("a leg the provider could not route is the local estimate, marked FALLBACK")
        void partialTable() {
            RoutingProviderPort osrm = adapter("OSRM_DRIVING", true, Optional.empty());
            when(osrm.matrix(any(), any())).thenReturn(Map.of(new RoutingPort.Leg(LIMA, CALLAO), road("11.200", 24)));
            RoutingService service = serviceWith(osrm);

            Map<RoutingPort.Leg, TravelEstimate> answers =
                    service.matrix(COMPANY, List.of(LIMA), List.of(CALLAO, AREQUIPA));

            assertThat(answers.get(new RoutingPort.Leg(LIMA, CALLAO)).source()).isEqualTo(RoutingSource.PROVIDER);
            TravelEstimate arequipa = answers.get(new RoutingPort.Leg(LIMA, AREQUIPA));
            assertThat(arequipa.source()).isEqualTo(RoutingSource.FALLBACK);
            assertThat(arequipa.provider()).isEqualTo(LocalGeodesicRoutingProvider.NAME);
            // The caller's order survives the batching.
            assertThat(answers.keySet()).containsExactly(
                    new RoutingPort.Leg(LIMA, CALLAO), new RoutingPort.Leg(LIMA, AREQUIPA));
        }

        @Test
        @DisplayName("a provider that blows up mid-matrix degrades the whole matrix to estimates, never an error")
        void providerThrows() {
            RoutingProviderPort osrm = adapter("OSRM_DRIVING", true, Optional.empty());
            when(osrm.matrix(any(), any())).thenThrow(new IllegalStateException("connection reset"));
            RoutingService service = serviceWith(osrm);

            Map<RoutingPort.Leg, TravelEstimate> answers =
                    service.matrix(COMPANY, List.of(LIMA, CALLAO, AREQUIPA), List.of(LIMA, CALLAO, AREQUIPA));

            assertThat(answers).hasSize(6);
            assertThat(answers.values()).allSatisfy(answer -> assertThat(answer.isEstimated()).isTrue());
            assertThat(counter("tms.routing.provider.calls", "error")).isEqualTo(1);
        }

        @Test
        @DisplayName("cached road legs are served without asking the provider at all")
        void cacheHitsSkipTheProvider() {
            RoutingProviderPort osrm = adapter("OSRM_DRIVING", true, Optional.empty());
            TravelEstimateRow cachedRoad = new TravelEstimateRow(COMPANY, LIMA, CALLAO, road("11.200", 24),
                    OffsetDateTime.ofInstant(NOW.plusSeconds(3600), ZoneOffset.UTC));
            when(cache.findLeg(any(), org.mockito.ArgumentMatchers.eq("OSRM_DRIVING"), any(), any(), any(), any()))
                    .thenReturn(Optional.of(cachedRoad));
            RoutingService service = serviceWith(osrm);

            Map<RoutingPort.Leg, TravelEstimate> answers = service.matrix(COMPANY, List.of(LIMA), List.of(CALLAO));

            verify(osrm, never()).matrix(any(), any());
            assertThat(answers.get(new RoutingPort.Leg(LIMA, CALLAO)).servedFromCache()).isTrue();
            assertThat(answers.get(new RoutingPort.Leg(LIMA, CALLAO)).source()).isEqualTo(RoutingSource.PROVIDER);
        }

        /**
         * The defect this guards: with a provider configured, a leg it cannot answer is stored under
         * the local estimator's name. The next time, the lookup (under the provider's name) misses
         * again, and a blind insert would hit uq_travel_estimate_leg - which in PostgreSQL aborts the
         * caller's whole transaction. The existing fallback row must be found and refreshed instead.
         */
        @Test
        @DisplayName("a fallback stored while a provider is configured refreshes its own row instead of colliding")
        void fallbackRowIsRefreshedNotReinserted() {
            RoutingProviderPort osrm = adapter("OSRM_DRIVING", true, Optional.empty());
            TravelEstimateRow previousFallback = row(LIMA, CALLAO, "12.000", 30, NOW.plusSeconds(3600));
            when(cache.findLeg(any(), org.mockito.ArgumentMatchers.eq(LocalGeodesicRoutingProvider.NAME),
                    any(), any(), any(), any())).thenReturn(Optional.of(previousFallback));
            RoutingService service = serviceWith(osrm);

            TravelEstimate estimate = service.estimate(COMPANY, LIMA, CALLAO).orElseThrow();

            assertThat(estimate.isEstimated()).isTrue();
            ArgumentCaptor<TravelEstimateRow> saved = ArgumentCaptor.forClass(TravelEstimateRow.class);
            verify(cache).saveAndFlush(saved.capture());
            assertThat(saved.getValue()).isSameAs(previousFallback);
        }
    }

    // --- the bulk path (ADR-034 scale addendum) ------------------------------------------

    /**
     * Above {@code matrix-bulk-threshold} legs the matrix stops walking the cache leg by leg. The
     * threshold is set to two here so three points (six legs) take the bulk path.
     */
    @Nested
    @DisplayName("the bulk matrix path")
    class BulkMatrix {

        private final List<GeoPoint> points = List.of(LIMA, CALLAO, AREQUIPA);

        private RoutingService bulk(RoutingProviderPort... providers) {
            RoutingProperties small = new RoutingProperties(null, null, null, null, null, null, 2, 1);
            List<RoutingProviderPort> all = new java.util.ArrayList<>(List.of(providers));
            all.add(local);
            return new RoutingService(cache, bulkStore, all, local, small, meterRegistry, clock);
        }

        private TravelEstimate road(String km, int minutes) {
            return TravelEstimate.computed(new BigDecimal(km), Duration.ofMinutes(minutes), "OSRM_DRIVING",
                    RoutingSource.PROVIDER, OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC));
        }

        @Test
        @DisplayName("with no road provider, a large matrix is computed in memory and touches no table")
        void geodesicTouchesNothing() {
            Map<RoutingPort.Leg, TravelEstimate> answers = bulk().matrix(COMPANY, points, points);

            assertThat(answers).hasSize(6);
            assertThat(answers.values()).allMatch(TravelEstimate::isEstimated);
            assertThat(answers.get(new RoutingPort.Leg(LIMA, AREQUIPA)).distanceKm())
                    .isEqualByComparingTo(local.estimate(LIMA, AREQUIPA).orElseThrow().distanceKm());
            verifyNoInteractions(cache, bulkStore);
            assertThat(counter("tms.routing.lookups", "bulk-estimated")).isEqualTo(6);
        }

        @Test
        @DisplayName("with a provider: cache hits served, misses asked per block of origins, answers stored in bulk")
        @SuppressWarnings("unchecked")
        void providerInBlocks() {
            RoutingProviderPort osrm = adapter("OSRM_DRIVING", true, Optional.empty());
            TravelEstimate cachedLeg = road("11.000", 20).fromCache();
            when(bulkStore.findFresh(any(), any(), any(), any()))
                    .thenReturn(Map.of(new RoutingPort.Leg(LIMA, CALLAO), cachedLeg));
            // Answers only the rows it is asked about; Callao's row "fails" (empty) to prove a
            // failing block degrades only its own legs.
            when(osrm.matrix(any(), any())).thenAnswer(call -> {
                List<GeoPoint> origins = call.getArgument(0);
                if (origins.equals(List.of(LIMA))) {
                    return Map.of(new RoutingPort.Leg(LIMA, AREQUIPA), road("1010.000", 900));
                }
                if (origins.equals(List.of(AREQUIPA))) {
                    return Map.of(new RoutingPort.Leg(AREQUIPA, LIMA), road("1012.000", 905),
                            new RoutingPort.Leg(AREQUIPA, CALLAO), road("1015.000", 910));
                }
                return Map.of();
            });

            Map<RoutingPort.Leg, TravelEstimate> answers = bulk(osrm).matrix(COMPANY, points, points);

            assertThat(answers).hasSize(6);
            assertThat(answers.get(new RoutingPort.Leg(LIMA, CALLAO))).isSameAs(cachedLeg);
            assertThat(answers.get(new RoutingPort.Leg(LIMA, AREQUIPA)).isEstimated()).isFalse();
            assertThat(answers.get(new RoutingPort.Leg(CALLAO, LIMA)).isEstimated()).isTrue();
            assertThat(answers.get(new RoutingPort.Leg(CALLAO, AREQUIPA)).isEstimated()).isTrue();
            // One request per origin (chunk of one), and the cached leg was not asked again.
            verify(osrm, times(3)).matrix(any(), any());
            ArgumentCaptor<Map<RoutingPort.Leg, TravelEstimate>> stored = ArgumentCaptor.forClass(Map.class);
            verify(bulkStore).upsert(org.mockito.ArgumentMatchers.eq(COMPANY), stored.capture(), any());
            // Only what the provider measured is stored: estimates are cheaper to recompute.
            assertThat(stored.getValue()).containsOnlyKeys(new RoutingPort.Leg(LIMA, AREQUIPA),
                    new RoutingPort.Leg(AREQUIPA, LIMA), new RoutingPort.Leg(AREQUIPA, CALLAO));
            verify(cache, never()).findLeg(any(), any(), any(), any(), any(), any());
            verify(cache, never()).saveAndFlush(any(TravelEstimateRow.class));
            assertThat(counter("tms.routing.lookups", "bulk-estimated")).isEqualTo(2);
        }

        @Test
        @DisplayName("inside a read-only transaction the bulk path reads the cache and writes nothing")
        void readOnlyWritesNothing() {
            RoutingProviderPort osrm = adapter("OSRM_DRIVING", true, Optional.empty());
            when(bulkStore.findFresh(any(), any(), any(), any())).thenReturn(Map.of());
            when(osrm.matrix(any(), any())).thenReturn(Map.of(new RoutingPort.Leg(LIMA, CALLAO), road("11.2", 24)));
            RoutingService service = bulk(osrm);
            TransactionTemplate readOnly = new TransactionTemplate(new ResourcelessTransactionManager());
            readOnly.setReadOnly(true);

            Map<RoutingPort.Leg, TravelEstimate> answers =
                    readOnly.execute(status -> service.matrix(COMPANY, points, points));

            assertThat(answers).hasSize(6);
            verify(bulkStore).findFresh(any(), any(), any(), any());
            verify(bulkStore, never()).upsert(any(), any(), any());
        }
    }

    // --- fixtures --------------------------------------------------------------------

    private static RoutingProviderPort adapter(String name, boolean available, Optional<TravelEstimate> answer) {
        RoutingProviderPort adapter = mock(RoutingProviderPort.class);
        when(adapter.name()).thenReturn(name);
        when(adapter.isAvailable()).thenReturn(available);
        when(adapter.estimate(any(), any())).thenReturn(answer);
        return adapter;
    }

    private static TravelEstimateRow row(GeoPoint origin, GeoPoint destination, String km, int minutes,
            Instant expiresAt) {
        TravelEstimate estimate = TravelEstimate.computed(new BigDecimal(km), Duration.ofMinutes(minutes),
                LocalGeodesicRoutingProvider.NAME, RoutingSource.FALLBACK,
                OffsetDateTime.ofInstant(NOW.minusSeconds(60), ZoneOffset.UTC));
        return new TravelEstimateRow(COMPANY, origin, destination, estimate,
                OffsetDateTime.ofInstant(expiresAt, ZoneOffset.UTC));
    }
}
