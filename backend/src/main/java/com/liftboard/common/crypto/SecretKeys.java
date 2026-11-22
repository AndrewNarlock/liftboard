package com.liftboard.common.crypto;

import java.util.Arrays;
import java.util.Objects;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

/**
 * The server's own secret keys, loaded once at startup from the environment.
 *
 * <p>Production must supply both; development and tests get random keys (see
 * {@code SecretKeysConfig}). Neither key is ever logged or returned.
 *
 * @param tokenSigningKeyId identifies the token key inside each token, so the key can be rotated
 * @param tokenSigningKey signs access tokens (HMAC-SHA256)
 * @param hmacKey keys the HMACs that protect codes, IP addresses and local media URLs
 */
public record SecretKeys(String tokenSigningKeyId, byte[] tokenSigningKey, byte[] hmacKey) {

    /** Minimum key length: 256 bits, as HS256 and HMAC-SHA256 need for full strength. */
    public static final int MIN_KEY_BYTES = 32;

    /** Checks key lengths and copies the arrays so callers cannot change them later. */
    public SecretKeys {
        Objects.requireNonNull(tokenSigningKeyId, "tokenSigningKeyId");
        requireLength(tokenSigningKey, "tokenSigningKey");
        requireLength(hmacKey, "hmacKey");
        tokenSigningKey = tokenSigningKey.clone();
        hmacKey = hmacKey.clone();
    }

    /**
     * Returns the token signing key in the form the JWT library needs.
     *
     * @return an HMAC-SHA256 key
     */
    public SecretKey tokenSigningSecretKey() {
        return new SecretKeySpec(tokenSigningKey, "HmacSHA256");
    }

    @Override
    public byte[] tokenSigningKey() {
        return tokenSigningKey.clone();
    }

    @Override
    public byte[] hmacKey() {
        return hmacKey.clone();
    }

    /** Never prints key material. */
    @Override
    public String toString() {
        return "SecretKeys[tokenSigningKeyId=" + tokenSigningKeyId + ", keys=<hidden>]";
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof SecretKeys that
                && tokenSigningKeyId.equals(that.tokenSigningKeyId)
                && Arrays.equals(tokenSigningKey, that.tokenSigningKey)
                && Arrays.equals(hmacKey, that.hmacKey);
    }

    @Override
    public int hashCode() {
        return tokenSigningKeyId.hashCode();
    }

    private static void requireLength(byte[] key, String name) {
        Objects.requireNonNull(key, name);
        if (key.length < MIN_KEY_BYTES) {
            throw new IllegalArgumentException(name + " must be at least " + MIN_KEY_BYTES + " bytes");
        }
    }
}
