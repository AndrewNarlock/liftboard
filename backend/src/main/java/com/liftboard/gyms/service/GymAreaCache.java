package com.liftboard.gyms.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.liftboard.gyms.domain.BoundingBox;
import com.liftboard.gyms.service.GymViews.GymArea;
import java.util.function.Function;
import org.springframework.stereotype.Component;

/**
 * Keeps recent map answers in memory, keyed by the grid-snapped box, so many people looking at
 * the same city share one database query (docs/PLAN.md section 6.1, docs/adr/0009).
 *
 * <p>It lives in this process only: a gym change made here clears it at once, while a change made
 * by another process (the import) shows up when entries expire.
 */
@Component
public class GymAreaCache {

    private final Cache<BoundingBox, GymArea> cache;

    /**
     * Creates the cache.
     *
     * @param properties the TTL and size limit
     */
    public GymAreaCache(GymProperties properties) {
        this.cache = Caffeine.newBuilder()
                .expireAfterWrite(properties.areaCache().ttl())
                .maximumSize(properties.areaCache().maxEntries())
                .build();
    }

    /**
     * Returns the cached answer for a box, computing and storing it if missing.
     *
     * @param snappedBox a box from {@link BoundingBox#snappedToGrid()}
     * @param load computes the answer on a miss
     * @return the answer
     */
    public GymArea get(BoundingBox snappedBox, Function<BoundingBox, GymArea> load) {
        return cache.get(snappedBox, load);
    }

    /** Forgets every answer. Call after gyms change. */
    public void clear() {
        cache.invalidateAll();
    }
}
