package com.liftboard.auth.domain;

import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Locale;
import java.util.OptionalLong;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Time-based one-time passwords (RFC 6238 over RFC 4226): the six-digit codes that authenticator
 * apps such as Google Authenticator, Microsoft Authenticator or Aegis show. Staff use them as the
 * second factor on the admin page (docs/adr/0016).
 *
 * <p>Codes use HMAC-SHA1, six digits and 30-second steps, which every authenticator app supports.
 * One step either side of now is accepted to allow for clock drift, and a step that was already
 * used is refused, so a code seen over someone's shoulder cannot be replayed.
 */
public final class Totp {

    /** Digits in a code. */
    public static final int DIGITS = 6;
    /** Seconds per step. */
    public static final long STEP_SECONDS = 30;
    /** Bytes in a secret (160 bits, as RFC 4226 recommends). */
    public static final int SECRET_BYTES = 20;
    /** Steps accepted either side of the current one. */
    public static final int WINDOW = 1;

    private static final char[] BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".toCharArray();
    private static final int MODULUS = 1_000_000;

    private Totp() {
    }

    /**
     * Makes a new random secret.
     *
     * @param random the source of randomness
     * @return {@link #SECRET_BYTES} random bytes
     */
    public static byte[] newSecret(SecureRandom random) {
        byte[] secret = new byte[SECRET_BYTES];
        random.nextBytes(secret);
        return secret;
    }

    /**
     * Returns the step a moment falls in.
     *
     * @param at the moment
     * @return seconds since the epoch divided by {@link #STEP_SECONDS}
     */
    public static long stepAt(Instant at) {
        return Math.floorDiv(at.getEpochSecond(), STEP_SECONDS);
    }

    /**
     * Computes the code for a step.
     *
     * @param secret the shared secret
     * @param step the step
     * @return six digits, with leading zeros
     */
    public static String codeAt(byte[] secret, long step) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secret, "HmacSHA1"));
            byte[] hash = mac.doFinal(ByteBuffer.allocate(Long.BYTES).putLong(step).array());
            int offset = hash[hash.length - 1] & 0x0f;
            int binary = ((hash[offset] & 0x7f) << 24) | ((hash[offset + 1] & 0xff) << 16)
                    | ((hash[offset + 2] & 0xff) << 8) | (hash[offset + 3] & 0xff);
            return String.format(Locale.ROOT, "%06d", binary % MODULUS);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA1 is required by every Java runtime", e);
        }
    }

    /**
     * Checks a code the person typed.
     *
     * @param secret the shared secret
     * @param code what they typed; spaces are ignored
     * @param now the current time
     * @param lastUsedStep the step of the last accepted code, or {@code null} if none
     * @return the step the code belongs to, or empty if it is wrong, too old, or already used
     */
    public static OptionalLong matchingStep(byte[] secret, String code, Instant now, Long lastUsedStep) {
        if (code == null) {
            return OptionalLong.empty();
        }
        String typed = code.replace(" ", "");
        if (typed.length() != DIGITS || !typed.chars().allMatch(c -> c >= '0' && c <= '9')) {
            return OptionalLong.empty();
        }
        long current = stepAt(now);
        byte[] typedBytes = typed.getBytes(StandardCharsets.US_ASCII);
        long matched = Long.MIN_VALUE;
        // Check every step in the window without stopping early, so timing does not show which matched.
        for (long step = current - WINDOW; step <= current + WINDOW; step++) {
            byte[] expected = codeAt(secret, step).getBytes(StandardCharsets.US_ASCII);
            if (MessageDigest.isEqual(typedBytes, expected) && matched == Long.MIN_VALUE) {
                matched = step;
            }
        }
        if (matched == Long.MIN_VALUE || (lastUsedStep != null && matched <= lastUsedStep)) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(matched);
    }

    /**
     * Writes bytes in Base32 without padding, the form authenticator apps accept for manual entry.
     *
     * @param bytes the bytes
     * @return upper-case Base32
     */
    public static String base32(byte[] bytes) {
        StringBuilder out = new StringBuilder((bytes.length * 8 + 4) / 5);
        int buffer = 0;
        int bits = 0;
        for (byte b : bytes) {
            buffer = (buffer << 8) | (b & 0xff);
            bits += 8;
            while (bits >= 5) {
                out.append(BASE32[(buffer >> (bits - 5)) & 0x1f]);
                bits -= 5;
            }
        }
        if (bits > 0) {
            out.append(BASE32[(buffer << (5 - bits)) & 0x1f]);
        }
        return out.toString();
    }

    /**
     * Builds the {@code otpauth://} link that authenticator apps read from a QR code.
     *
     * @param issuer the service name shown in the app, for example {@code LiftBoard}
     * @param account the account label, for example a username
     * @param secret the shared secret
     * @return the link
     */
    public static String otpauthUri(String issuer, String account, byte[] secret) {
        String label = encode(issuer) + ":" + encode(account);
        return "otpauth://totp/" + label + "?secret=" + base32(secret) + "&issuer=" + encode(issuer)
                + "&algorithm=SHA1&digits=" + DIGITS + "&period=" + STEP_SECONDS;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
