package com.liftboard.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.liftboard.common.crypto.Hashing;
import com.liftboard.common.crypto.SecretKeys;
import com.liftboard.common.error.RateLimitedException;
import com.liftboard.common.id.Ids;
import com.liftboard.common.ratelimit.RateLimit;
import com.liftboard.common.ratelimit.RateLimiter;
import com.liftboard.common.text.Text;
import com.liftboard.common.web.ClientInfo;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** The small shared building blocks every feature relies on. */
class CommonBuildingBlocksTest {

    @Nested
    class UuidV7 {

        @Test
        void isVersion7WithTheIetfVariant() {
            UUID id = Ids.newId();
            assertThat(id.version()).isEqualTo(7);
            assertThat(id.variant()).isEqualTo(2);
        }

        @Test
        void startsWithTheTimestampSoIdsSortByCreationTime() {
            Instant t = Instant.parse("2026-11-22T10:00:00Z");
            UUID earlier = Ids.newId(Clock.fixed(t, ZoneOffset.UTC));
            UUID later = Ids.newId(Clock.fixed(t.plusMillis(1), ZoneOffset.UTC));

            assertThat(earlier.getMostSignificantBits() >>> 16).isEqualTo(t.toEpochMilli());
            assertThat(later.compareTo(earlier)).isPositive();
        }

        @Test
        void idsMadeInTheSameMillisecondAreStillUnique() {
            Clock fixed = Clock.fixed(Instant.now(), ZoneOffset.UTC);
            Set<UUID> ids = new HashSet<>();
            for (int i = 0; i < 10_000; i++) {
                ids.add(Ids.newId(fixed));
            }
            assertThat(ids).hasSize(10_000);
        }
    }

    @Nested
    class Hashes {

        @Test
        void randomDigitsHaveTheRequestedLengthIncludingLeadingZeros() {
            for (int i = 0; i < 1000; i++) {
                assertThat(Hashing.randomDigits(6)).matches("\\d{6}");
            }
            assertThatThrownBy(() -> Hashing.randomDigits(0)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> Hashing.randomDigits(10)).isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void randomTokensAreUrlSafeAndUnique() {
            String a = Hashing.randomToken(32);
            assertThat(a).matches("[A-Za-z0-9_-]{43}");
            assertThat(Hashing.randomToken(32)).isNotEqualTo(a);
        }

        @Test
        void hmacDependsOnTheKey() {
            byte[] k1 = new byte[32];
            byte[] k2 = new byte[32];
            k2[0] = 1;
            assertThat(Hashing.hmacSha256(k1, "x")).isNotEqualTo(Hashing.hmacSha256(k2, "x")).hasSize(32);
            assertThat(Hashing.hmacSha256Hex(k1, "x")).hasSize(64);
        }

        @Test
        void constantTimeEqualsHandlesNulls() {
            assertThat(Hashing.constantTimeEquals(new byte[] {1}, new byte[] {1})).isTrue();
            assertThat(Hashing.constantTimeEquals(new byte[] {1}, new byte[] {2})).isFalse();
            assertThat(Hashing.constantTimeEquals(null, new byte[] {1})).isFalse();
            assertThat(Hashing.constantTimeEquals(new byte[] {1}, null)).isFalse();
        }

        @Test
        void sha256OfKnownValue() {
            assertThat(java.util.HexFormat.of().formatHex(Hashing.sha256("abc")))
                    .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        }
    }

    @Nested
    class Keys {

        @Test
        void rejectsShortKeysAndNeverPrintsThem() {
            assertThatThrownBy(() -> new SecretKeys("k1", new byte[31], new byte[32]))
                    .isInstanceOf(IllegalArgumentException.class);
            SecretKeys keys = new SecretKeys("k1", new byte[32], new byte[32]);
            assertThat(keys.toString()).contains("hidden").doesNotContain("[0");
            assertThat(keys.tokenSigningSecretKey().getAlgorithm()).isEqualTo("HmacSHA256");
        }

        @Test
        void copiesKeysSoCallersCannotChangeThem() {
            byte[] raw = new byte[32];
            SecretKeys keys = new SecretKeys("k1", raw, raw);
            raw[0] = 9;
            keys.hmacKey()[1] = 9;
            assertThat(keys.hmacKey()[0]).isZero();
            assertThat(keys.hmacKey()[1]).isZero();
            assertThat(keys).isEqualTo(new SecretKeys("k1", new byte[32], new byte[32]));
            assertThat(keys.hashCode()).isEqualTo("k1".hashCode());
        }
    }

    @Nested
    class TextCleaning {

        @Test
        void removesControlAndDisguisingCharactersButKeepsEmoji() {
            assertThat(Text.singleLine("  Sam‮\u0000 \n lifter ")).isEqualTo("Sam  lifter");
            assertThat(Text.singleLine("👨‍👩‍👧"))
                    .isEqualTo("👨‍👩‍👧");
            assertThat(Text.multiLine("a\r\nb\tc\u0007")).isEqualTo("a\nb\tc");
        }

        @Test
        void blankBecomesNull() {
            assertThat(Text.singleLine("   ")).isNull();
            assertThat(Text.multiLine("​")).isNull();
            assertThat(Text.singleLine(null)).isNull();
            assertThat(Text.multiLine(null)).isNull();
        }

        @Test
        void normalizesEmails() {
            assertThat(Text.normalizeEmail("  Sam@Example.COM ")).isEqualTo("sam@example.com");
            assertThat(Text.normalizeEmail(null)).isNull();
        }
    }

    @Nested
    class RateLimits {

        @Test
        void allowsTheCapacityThenRefusesWithAWait() {
            RateLimiter limiter = new RateLimiter();
            RateLimit limit = new RateLimit("test", 3, Duration.ofMinutes(1));
            for (int i = 0; i < 3; i++) {
                limiter.consume(limit, "key");
            }
            assertThatThrownBy(() -> limiter.consume(limit, "KEY"))
                    .isInstanceOfSatisfying(RateLimitedException.class, e -> {
                        assertThat(e.retryAfter()).isPositive();
                        assertThat(e.retryAfterSeconds()).isBetween(1L, 60L);
                    });
            limiter.consume(limit, "another key");
        }

        @Test
        void rejectsNonsenseRules() {
            assertThatThrownBy(() -> new RateLimit("", 1, Duration.ofSeconds(1))).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new RateLimit("x", 0, Duration.ofSeconds(1))).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new RateLimit("x", 1, Duration.ZERO)).isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void retryAfterRoundsUpToWholeSeconds() {
            assertThat(new RateLimitedException(Duration.ofMillis(1)).retryAfterSeconds()).isEqualTo(1);
            assertThat(new RateLimitedException(Duration.ofMillis(2500)).retryAfterSeconds()).isEqualTo(3);
            assertThat(new RateLimitedException(Duration.ZERO).retryAfterSeconds()).isEqualTo(1);
        }
    }

    @Nested
    class Clients {

        @Test
        void normalizesMissingAndOverlongValues() {
            ClientInfo info = new ClientInfo(" ", "x".repeat(500));
            assertThat(info.ipAddress()).isEqualTo("unknown");
            assertThat(info.userAgent()).hasSize(ClientInfo.MAX_USER_AGENT);
            assertThat(new ClientInfo("1.2.3.4", "  ").userAgent()).isNull();
        }
    }
}
