package com.ebim.tms.shared.cache;

import com.ebim.tms.shared.security.CompanyScope;
import com.ebim.tms.shared.security.Permission;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * A short-lived, tenant-keyed cache for an expensive read that many people ask for at once
 * (workstream E2, {@code docs/performance/SCALE_10K_2026-12.md} section 4.4).
 *
 * <p><b>What may go in it.</b> Only a read whose answer is the same for everybody with the same
 * {@link CompanyScope} - so the key is not the company alone but the company, the carrier a portal
 * user is bound to, the time zone and the exact permission set ({@link #scopeKey}): two people who
 * would be shown different sections never share an entry. Never authorization state (KNOWN_LIMITATIONS
 * §7: a cache that keeps a revoked membership alive is a security regression), never a write.
 *
 * <p><b>Staleness is the price, and it is bounded.</b> An entry lives {@code ttl} and is then read
 * again; nothing evicts it early on a write. A TTL of zero turns the cache off (the test profile
 * does, so integration tests that change data and read it back see their own change).
 *
 * <p><b>One load per key.</b> Twenty dispatchers whose screens poll on the same minute would
 * otherwise all miss together and run the same heavy read twenty times; concurrent misses for one
 * key wait for the single load in flight. A failed load is not cached.
 *
 * @param <V> an immutable view
 */
public final class TenantReadCache<V> {

    private final Duration ttl;
    private final int maxEntries;
    private final Clock clock;
    private final Map<String, Entry<V>> entries = new ConcurrentHashMap<>();

    public TenantReadCache(Duration ttl, int maxEntries, Clock clock) {
        this.ttl = ttl == null || ttl.isNegative() ? Duration.ZERO : ttl;
        this.maxEntries = Math.max(1, maxEntries);
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public boolean enabled() {
        return !ttl.isZero();
    }

    /**
     * The cached answer for this scope and key, or {@code loader}'s, stored for {@code ttl}.
     *
     * @param key what distinguishes two reads of the same scope (the filter), never null
     */
    public V get(CompanyScope scope, String key, Supplier<V> loader) {
        if (!enabled()) {
            return loader.get();
        }
        String fullKey = scopeKey(scope) + "#" + key;
        Instant now = clock.instant();
        Entry<V> fresh = new Entry<>(new CompletableFuture<>(), now.plus(ttl));
        Entry<V> current = entries.compute(fullKey,
                (k, existing) -> existing != null && existing.expiresAt().isAfter(now) ? existing : fresh);
        if (current == fresh) {
            prune(now);
            try {
                V value = loader.get();
                fresh.value().complete(value);
                return value;
            } catch (RuntimeException | Error failed) {
                entries.remove(fullKey, fresh);
                fresh.value().completeExceptionally(failed);
                throw failed;
            }
        }
        try {
            return current.value().join();
        } catch (CompletionException failed) {
            // The load we waited for failed; ours is the caller's to retry, uncached.
            return loader.get();
        }
    }

    /** Everything held for this company, for a caller that knows its data just changed. */
    public void evictCompany(java.util.UUID companyId) {
        String prefix = companyId + "|";
        entries.keySet().removeIf(key -> key.startsWith(prefix));
    }

    int size() {
        return entries.size();
    }

    private void prune(Instant now) {
        if (entries.size() <= maxEntries) {
            return;
        }
        entries.entrySet().removeIf(entry -> !entry.getValue().expiresAt().isAfter(now));
        if (entries.size() > maxEntries) {
            // Still over: drop arbitrary entries. A cache this short-lived holds nothing worth ranking.
            entries.keySet().stream().limit(entries.size() - maxEntries).toList().forEach(entries::remove);
        }
    }

    /**
     * Everything about a scope that can change what a read returns: the company, the carrier a
     * portal user is bound to (RLS narrows their rows), the time zone ("today") and the permissions
     * (sections are omitted without them). Membership ids and names do not change an answer.
     */
    static String scopeKey(CompanyScope scope) {
        String permissions = scope.permissions().stream().map(Permission::name).sorted()
                .collect(Collectors.joining(","));
        // The permission list itself, not a hash of it: a collision would hand one person's sections
        // to another, and a few hundred bytes of key is cheap.
        return scope.companyId() + "|" + scope.carrierId() + "|" + scope.driverId() + "|" + scope.timeZone() + "|" + permissions;
    }

    private record Entry<V>(CompletableFuture<V> value, Instant expiresAt) {
    }
}
