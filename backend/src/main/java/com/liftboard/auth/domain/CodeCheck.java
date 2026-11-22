package com.liftboard.auth.domain;

import com.liftboard.common.crypto.Hashing;
import java.time.Instant;

/**
 * The result of checking an emailed code, and the shared rule for checking one.
 *
 * <p>Rule: a code is accepted only if it has not expired, has had fewer than the allowed wrong
 * attempts, and matches. A wrong guess counts as an attempt; so does any guess once the limit is
 * reached, so a dead code stays dead.
 */
public enum CodeCheck {
    /** The code matched. */
    ACCEPTED,
    /** The code did not match. */
    WRONG,
    /** The code has expired. */
    EXPIRED,
    /** Too many wrong attempts; the code no longer works. */
    TOO_MANY_ATTEMPTS;

    /**
     * Applies the rule.
     *
     * @param storedHash the HMAC of the real code
     * @param candidateHash the HMAC of the code that was entered
     * @param attempts wrong attempts so far
     * @param maxAttempts the allowed number of wrong attempts
     * @param expiresAt when the code expires
     * @param now the current time
     * @return the result; the caller records an attempt for anything but {@link #ACCEPTED}
     */
    static CodeCheck evaluate(byte[] storedHash, byte[] candidateHash, int attempts, int maxAttempts,
            Instant expiresAt, Instant now) {
        if (attempts >= maxAttempts) {
            return TOO_MANY_ATTEMPTS;
        }
        if (!now.isBefore(expiresAt)) {
            return EXPIRED;
        }
        return Hashing.constantTimeEquals(storedHash, candidateHash) ? ACCEPTED : WRONG;
    }
}
