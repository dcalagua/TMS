package com.ebim.tms.shared.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The workstream E2 read cache: tenant-keyed, scope-exact, short-lived, one load per key. */
class TenantReadCacheTest {

    private static final UUID COMPANY_A = UUID.randomUUID();
    private static final UUID COMPANY_B = UUID.randomUUID();

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-01T12:00:00Z"));

    private static CompanyScope scope(UUID company, Set<Permission> permissions, UUID carrier) {
        return new CompanyScope(company, "C", "Company", "America/Lima", UUID.randomUUID(), "O", "Org",
                permissions, carrier);
    }

    private static CompanyScope scope(UUID company) {
        return scope(company, EnumSet.of(Permission.MONITORING_TRANSPORT_READ), null);
    }

    @Test
    @DisplayName("a second read within the TTL is served from the cache; after it, loaded again")
    void ttl() {
        TenantReadCache<String> cache = new TenantReadCache<>(Duration.ofSeconds(15), 100, clock);
        AtomicInteger loads = new AtomicInteger();

        assertThat(cache.get(scope(COMPANY_A), "k", () -> "v" + loads.incrementAndGet())).isEqualTo("v1");
        clock.advance(Duration.ofSeconds(14));
        assertThat(cache.get(scope(COMPANY_A), "k", () -> "v" + loads.incrementAndGet())).isEqualTo("v1");
        clock.advance(Duration.ofSeconds(2));
        assertThat(cache.get(scope(COMPANY_A), "k", () -> "v" + loads.incrementAndGet())).isEqualTo("v2");
    }

    @Test
    @DisplayName("never shared across companies, carriers or permission sets")
    void scopeExact() {
        TenantReadCache<String> cache = new TenantReadCache<>(Duration.ofMinutes(1), 100, clock);
        cache.get(scope(COMPANY_A), "k", () -> "A");

        assertThat(cache.get(scope(COMPANY_B), "k", () -> "B")).isEqualTo("B");
        assertThat(cache.get(scope(COMPANY_A, EnumSet.of(Permission.MONITORING_TRANSPORT_READ), UUID.randomUUID()),
                "k", () -> "A-carrier")).isEqualTo("A-carrier");
        assertThat(cache.get(scope(COMPANY_A, EnumSet.of(Permission.MONITORING_TRANSPORT_READ,
                Permission.ORDERS_ORDER_READ), null), "k", () -> "A-more")).isEqualTo("A-more");
        assertThat(cache.get(scope(COMPANY_A), "other", () -> "A-other")).isEqualTo("A-other");
        assertThat(cache.get(scope(COMPANY_A), "k", () -> "unexpected")).isEqualTo("A");
    }

    @Test
    @DisplayName("a TTL of zero is no cache at all")
    void zeroIsOff() {
        TenantReadCache<String> cache = new TenantReadCache<>(Duration.ZERO, 100, clock);
        AtomicInteger loads = new AtomicInteger();
        cache.get(scope(COMPANY_A), "k", () -> "v" + loads.incrementAndGet());
        cache.get(scope(COMPANY_A), "k", () -> "v" + loads.incrementAndGet());
        assertThat(loads).hasValue(2);
        assertThat(cache.enabled()).isFalse();
    }

    @Test
    @DisplayName("a failed load is not cached")
    void failureNotCached() {
        TenantReadCache<String> cache = new TenantReadCache<>(Duration.ofMinutes(1), 100, clock);
        assertThatThrownBy(() -> cache.get(scope(COMPANY_A), "k", () -> {
            throw new IllegalStateException("boom");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(cache.get(scope(COMPANY_A), "k", () -> "ok")).isEqualTo("ok");
    }

    @Test
    @DisplayName("concurrent misses for one key run one load")
    void oneLoadPerKey() throws Exception {
        TenantReadCache<String> cache = new TenantReadCache<>(Duration.ofMinutes(1), 100, clock);
        AtomicInteger loads = new AtomicInteger();
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            Future<?>[] calls = new Future<?>[8];
            for (int i = 0; i < calls.length; i++) {
                calls[i] = pool.submit(() -> cache.get(scope(COMPANY_A), "k", () -> {
                    loads.incrementAndGet();
                    try {
                        release.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                    return "v";
                }));
            }
            Thread.sleep(200);
            release.countDown();
            for (Future<?> call : calls) {
                assertThat(call.get(5, TimeUnit.SECONDS)).isEqualTo("v");
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(loads).hasValue(1);
    }

    @Test
    @DisplayName("bounded: expired entries are dropped first, then whatever keeps it under the cap")
    void bounded() {
        TenantReadCache<String> cache = new TenantReadCache<>(Duration.ofSeconds(10), 3, clock);
        for (int i = 0; i < 10; i++) {
            cache.get(scope(COMPANY_A), "k" + i, () -> "v");
        }
        assertThat(cache.size()).isLessThanOrEqualTo(4);
    }

    @Test
    @DisplayName("evictCompany drops one company's entries and no other's")
    void evictCompany() {
        TenantReadCache<String> cache = new TenantReadCache<>(Duration.ofMinutes(1), 100, clock);
        cache.get(scope(COMPANY_A), "k", () -> "A");
        cache.get(scope(COMPANY_B), "k", () -> "B");
        cache.evictCompany(COMPANY_A);
        assertThat(cache.get(scope(COMPANY_A), "k", () -> "A2")).isEqualTo("A2");
        assertThat(cache.get(scope(COMPANY_B), "k", () -> "B2")).isEqualTo("B");
    }

    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
