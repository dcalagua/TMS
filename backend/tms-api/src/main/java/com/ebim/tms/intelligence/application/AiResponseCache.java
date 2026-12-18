package com.ebim.tms.intelligence.application;

import com.ebim.tms.intelligence.domain.AiResult;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Model answers already paid for, by company + feature + situation. In memory and per instance
 * (the WMS reasoning, kept): losing it on restart costs one call, while a table of cached prose
 * would be one more thing that ages and that somebody must invalidate when a prompt changes.
 *
 * <p>The key is the <b>situation</b> - a hash of the deterministic findings - not the raw facts: the
 * facts move every minute, the findings change when the problem changes, and the problem is what
 * the prose describes. Only {@code OK} answers are stored: caching "no answer" would turn a
 * momentary provider hiccup into ten minutes without one.
 *
 * <p>Access-ordered LRU, so the situation everybody keeps looking at is the last to be evicted.
 */
@Component
public class AiResponseCache {

    private static final int MAX_ENTRIES = 500;

    private final Clock clock;
    private final Duration ttl;
    private final Map<String, Entry> entries = Collections.synchronizedMap(
            new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Entry> eldest) {
                    return size() > MAX_ENTRIES;
                }
            });

    public AiResponseCache(AiProperties properties, Clock clock) {
        this.clock = clock;
        this.ttl = properties.cacheTtl();
    }

    Optional<AiResult> find(UUID companyId, String feature, String situation) {
        if (situation == null || ttl.isZero()) {
            return Optional.empty();
        }
        String key = key(companyId, feature, situation);
        Entry entry = entries.get(key);
        if (entry == null) {
            return Optional.empty();
        }
        if (entry.expiresAt().isBefore(clock.instant())) {
            entries.remove(key, entry);
            return Optional.empty();
        }
        return Optional.of(entry.result().asCached());
    }

    void store(UUID companyId, String feature, String situation, AiResult result) {
        if (situation == null || ttl.isZero() || !result.isOk()) {
            return;
        }
        entries.put(key(companyId, feature, situation), new Entry(result, clock.instant().plus(ttl)));
    }

    /** Drops one company's answers - used when its switch changes, so a re-enable starts fresh. */
    void evictCompany(UUID companyId) {
        String prefix = companyId + "|";
        synchronized (entries) {
            entries.keySet().removeIf(key -> key.startsWith(prefix));
        }
    }

    private static String key(UUID companyId, String feature, String situation) {
        return companyId + "|" + feature + "|" + situation;
    }

    private record Entry(AiResult result, Instant expiresAt) {
    }
}
