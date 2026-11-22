package com.liftboard.auth.service;

import com.liftboard.common.crypto.Hashing;
import com.liftboard.common.crypto.SecretKeys;
import org.springframework.stereotype.Component;

/**
 * Makes and hashes the 6-digit codes emailed for signup and password reset.
 *
 * <p>A 6-digit code is easy to brute-force offline, so it is stored as an HMAC keyed with a server
 * secret: a stolen database alone does not reveal live codes. The purpose and a subject (the email
 * or user id) are mixed in, so a code for one purpose or person never works for another.
 */
@Component
public class Codes {

    /** Digits per code. */
    static final int DIGITS = 6;

    private final SecretKeys keys;

    /**
     * Creates the helper.
     *
     * @param keys provides the HMAC key
     */
    public Codes(SecretKeys keys) {
        this.keys = keys;
    }

    /**
     * Returns a new random code.
     *
     * @return six digits, for example {@code "042917"}
     */
    public String newCode() {
        return Hashing.randomDigits(DIGITS);
    }

    /**
     * Hashes a code for storage or comparison.
     *
     * @param purpose what the code is for, for example {@code signup}
     * @param subject who it is for: the normalized email or the user id
     * @param code the digits; spaces and dashes are ignored so "042 917" also works
     * @return 32 bytes
     */
    public byte[] hash(String purpose, String subject, String code) {
        String digits = code == null ? "" : code.replaceAll("[\\s-]", "");
        return Hashing.hmacSha256(keys.hmacKey(), "code\n" + purpose + "\n" + subject + "\n" + digits);
    }
}
