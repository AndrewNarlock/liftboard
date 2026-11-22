package com.liftboard.common.id;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.UUID;

/**
 * Creates primary keys: UUID version 7 (RFC 9562).
 *
 * <p>A version 7 id starts with the creation time in milliseconds, so new rows land at the end of
 * the primary-key index instead of at random places, which keeps indexes compact. The remaining 74
 * bits are random, so ids cannot be guessed.
 */
public final class Ids {

    private static final SecureRandom RANDOM = new SecureRandom();

    private Ids() {
    }

    /**
     * Returns a new id stamped with the current system time.
     *
     * @return a version 7, IETF-variant UUID
     */
    public static UUID newId() {
        return newId(Clock.systemUTC());
    }

    /**
     * Returns a new id stamped with the given clock's time.
     *
     * @param clock where the timestamp comes from
     * @return a version 7, IETF-variant UUID
     */
    public static UUID newId(Clock clock) {
        long millis = clock.millis();
        byte[] random = new byte[10];
        RANDOM.nextBytes(random);

        // 48 bits of time, 4 bits of version (7), 12 random bits.
        long high = (millis & 0xFFFF_FFFF_FFFFL) << 16
                | 0x7000L
                | ((random[0] & 0x0FL) << 8) | (random[1] & 0xFFL);
        // 2 bits of variant (binary 10), 62 random bits.
        long low = 0x8000_0000_0000_0000L | ((random[2] & 0x3FL) << 56);
        for (int i = 3; i < 10; i++) {
            low |= (random[i] & 0xFFL) << (8 * (9 - i));
        }
        return new UUID(high, low);
    }
}
