package com.liftboard.common.ratelimit;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.liftboard.common.error.RateLimitedException;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import java.time.Duration;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Token-bucket rate limits kept in memory (Bucket4j).
 *
 * <p>One bucket exists per rule and key (for example, rule {@code login-ip} and key
 * {@code 203.0.113.7}). Idle buckets are dropped after a day and the number of buckets is capped,
 * so a flood of distinct keys cannot exhaust memory. State is lost on restart and not shared
 * between servers; docs/security.md records that trade-off.
 */
@Component
public class RateLimiter {

    private static final Logger log = LoggerFactory.getLogger(RateLimiter.class);
    private static final long MAX_BUCKETS = 200_000;

    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
            .maximumSize(MAX_BUCKETS)
            .expireAfterAccess(Duration.ofDays(1))
            .build();

    /**
     * Uses one request from the bucket for this rule and key, or refuses.
     *
     * @param limit the rule
     * @param key what is being limited, such as an IP address or a normalized email; matched
     *     case-insensitively
     * @throws RateLimitedException if the bucket is empty, with the time until the next request
     *     is allowed
     */
    public void consume(RateLimit limit, String key) {
        Bucket bucket = buckets.get(bucketKey(limit, key), unused -> newBucket(limit));
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        if (!probe.isConsumed()) {
            log.info("Rate limit {} reached", limit.name());
            throw new RateLimitedException(Duration.ofNanos(probe.getNanosToWaitForRefill()));
        }
    }

    /** Forgets every bucket. For tests. */
    void reset() {
        buckets.invalidateAll();
    }

    private static String bucketKey(RateLimit limit, String key) {
        return limit.name() + '|' + (key == null ? "" : key.toLowerCase(Locale.ROOT));
    }

    private static Bucket newBucket(RateLimit limit) {
        return Bucket.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(limit.capacity())
                        .refillGreedy(limit.capacity(), limit.period())
                        .build())
                .build();
    }
}
