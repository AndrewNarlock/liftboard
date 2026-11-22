package com.liftboard.common.crypto;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Small, safe wrappers around the JDK's hashing and random number APIs.
 *
 * <p>Use {@link #sha256} for values that are already unguessable (refresh tokens), and
 * {@link #hmacSha256} for values that are guessable (6-digit codes, IP addresses), so a leaked
 * database alone does not reveal them.
 */
public final class Hashing {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();

    private Hashing() {
    }

    /**
     * Hashes text with SHA-256.
     *
     * @param value the text, encoded as UTF-8
     * @return 32 bytes
     */
    public static byte[] sha256(String value) {
        return sha256(value.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Hashes bytes with SHA-256.
     *
     * @param value the input
     * @return 32 bytes
     */
    public static byte[] sha256(byte[] value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is missing from this JVM", e);
        }
    }

    /**
     * Computes an HMAC-SHA256.
     *
     * @param key the secret key, at least 32 bytes
     * @param value the text, encoded as UTF-8
     * @return 32 bytes
     */
    public static byte[] hmacSha256(byte[] key, String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 is unavailable", e);
        }
    }

    /**
     * Computes an HMAC-SHA256 and encodes it as lowercase hex.
     *
     * @param key the secret key
     * @param value the text
     * @return 64 hex characters
     */
    public static String hmacSha256Hex(byte[] key, String value) {
        return HexFormat.of().formatHex(hmacSha256(key, value));
    }

    /**
     * Compares two byte arrays in time that does not depend on where they differ, so an attacker
     * cannot learn a secret one byte at a time from response times.
     *
     * @param a the first value, may be {@code null}
     * @param b the second value, may be {@code null}
     * @return {@code true} only if both are non-null and equal
     */
    public static boolean constantTimeEquals(byte[] a, byte[] b) {
        return a != null && b != null && MessageDigest.isEqual(a, b);
    }

    /**
     * Returns a random token suitable for a credential, such as a refresh token.
     *
     * @param bytes how many random bytes; 32 gives 256 bits
     * @return the bytes encoded as URL-safe base64 without padding
     */
    public static String randomToken(int bytes) {
        byte[] buffer = new byte[bytes];
        RANDOM.nextBytes(buffer);
        return URL_ENCODER.encodeToString(buffer);
    }

    /**
     * Returns a random string of decimal digits, with every value equally likely.
     *
     * @param digits how many digits, between 1 and 9
     * @return for example {@code "042917"}
     */
    public static String randomDigits(int digits) {
        if (digits < 1 || digits > 9) {
            throw new IllegalArgumentException("digits must be 1-9");
        }
        int bound = (int) Math.pow(10, digits);
        return String.format(Locale.ROOT, "%0" + digits + "d", RANDOM.nextInt(bound));
    }
}
