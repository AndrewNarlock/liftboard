package com.liftboard.auth.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** TOTP codes, checked against the RFC 6238 test vectors, and the replay and window rules. */
class TotpTest {

    /** The RFC 6238 appendix B secret for SHA-1: the ASCII bytes of "12345678901234567890". */
    private static final byte[] RFC_SECRET = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

    @ParameterizedTest
    @CsvSource({
        // Unix time, the 8-digit code from the RFC; we use its last 6 digits.
        "59, 94287082",
        "1111111109, 07081804",
        "1111111111, 14050471",
        "1234567890, 89005924",
        "2000000000, 69279037",
        "20000000000, 65353130",
    })
    void matchesTheRfcTestVectors(long unixTime, String eightDigits) {
        long step = Totp.stepAt(Instant.ofEpochSecond(unixTime));
        assertThat(Totp.codeAt(RFC_SECRET, step)).isEqualTo(eightDigits.substring(2));
    }

    @Test
    void acceptsTheCurrentCodeAndOneStepEitherSide() {
        Instant now = Instant.ofEpochSecond(1_700_000_000L);
        long step = Totp.stepAt(now);
        for (long offset = -1; offset <= 1; offset++) {
            String code = Totp.codeAt(RFC_SECRET, step + offset);
            assertThat(Totp.matchingStep(RFC_SECRET, code, now, null)).hasValue(step + offset);
        }
        assertThat(Totp.matchingStep(RFC_SECRET, Totp.codeAt(RFC_SECRET, step - 2), now, null)).isEmpty();
        assertThat(Totp.matchingStep(RFC_SECRET, Totp.codeAt(RFC_SECRET, step + 2), now, null)).isEmpty();
    }

    @Test
    void refusesACodeFromAStepAlreadyUsed() {
        Instant now = Instant.ofEpochSecond(1_700_000_000L);
        long step = Totp.stepAt(now);
        String code = Totp.codeAt(RFC_SECRET, step);
        assertThat(Totp.matchingStep(RFC_SECRET, code, now, step)).isEmpty();
        assertThat(Totp.matchingStep(RFC_SECRET, code, now, step + 1)).isEmpty();
        assertThat(Totp.matchingStep(RFC_SECRET, code, now, step - 1)).isEqualTo(OptionalLong.of(step));
    }

    @Test
    void ignoresSpacesInTheTypedCode() {
        Instant now = Instant.ofEpochSecond(1_700_000_000L);
        String code = Totp.codeAt(RFC_SECRET, Totp.stepAt(now));
        assertThat(Totp.matchingStep(RFC_SECRET, code.substring(0, 3) + " " + code.substring(3), now, null)).isPresent();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "12345", "1234567", "abcdef", "12345a", "１２３４５６"})
    void refusesMalformedCodes(String code) {
        assertThat(Totp.matchingStep(RFC_SECRET, code, Instant.now(), null)).isEmpty();
    }

    @Test
    void refusesNull() {
        assertThat(Totp.matchingStep(RFC_SECRET, null, Instant.now(), null)).isEmpty();
    }

    @Test
    void makesRandomSecretsOfTheRightSize() {
        SecureRandom random = new SecureRandom();
        byte[] a = Totp.newSecret(random);
        byte[] b = Totp.newSecret(random);
        assertThat(a).hasSize(Totp.SECRET_BYTES).isNotEqualTo(b);
    }

    @Test
    void writesBase32AsAuthenticatorAppsExpect() {
        // RFC 4648 test vectors.
        assertThat(Totp.base32("".getBytes(StandardCharsets.US_ASCII))).isEmpty();
        assertThat(Totp.base32("f".getBytes(StandardCharsets.US_ASCII))).isEqualTo("MY");
        assertThat(Totp.base32("fo".getBytes(StandardCharsets.US_ASCII))).isEqualTo("MZXQ");
        assertThat(Totp.base32("foo".getBytes(StandardCharsets.US_ASCII))).isEqualTo("MZXW6");
        assertThat(Totp.base32("foobar".getBytes(StandardCharsets.US_ASCII))).isEqualTo("MZXW6YTBOI");
        assertThat(Totp.base32(RFC_SECRET)).isEqualTo("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");
    }

    @Test
    void buildsTheOtpauthLink() {
        assertThat(Totp.otpauthUri("LiftBoard Admin", "sam_lifts", RFC_SECRET)).isEqualTo(
                "otpauth://totp/LiftBoard%20Admin:sam_lifts?secret=GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ" // gitleaks:allow (RFC 6238 test vector)
                        + "&issuer=LiftBoard%20Admin&algorithm=SHA1&digits=6&period=30");
    }

    @Test
    void anAdminIncludesEveryRole() {
        assertThat(StaffRole.ADMIN.includes(StaffRole.MODERATOR)).isTrue();
        assertThat(StaffRole.ADMIN.includes(StaffRole.ADMIN)).isTrue();
        assertThat(StaffRole.MODERATOR.includes(StaffRole.MODERATOR)).isTrue();
        assertThat(StaffRole.MODERATOR.includes(StaffRole.ADMIN)).isFalse();
    }
}
