package com.liftboard.auth.domain;

import com.liftboard.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A single-use emailed code for an existing account, such as a password reset. Stored only as an
 * HMAC. At most one live code exists per user and purpose (a unique index enforces it).
 */
@Entity
@Table(name = "one_time_codes")
public class OneTimeCode extends BaseEntity {

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "purpose", nullable = false, updatable = false)
    private CodePurpose purpose;

    @Column(name = "code_hash", nullable = false, updatable = false)
    private byte[] codeHash;

    @Column(name = "attempts", nullable = false)
    private short attempts;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "consumed_at")
    private Instant consumedAt;

    /** For JPA only. */
    protected OneTimeCode() {
    }

    /**
     * Creates a code.
     *
     * @param id the new id
     * @param userId the account it is for
     * @param purpose what it is for
     * @param codeHash the HMAC of the code
     * @param now the current time
     * @param expiresAt when it expires
     */
    public OneTimeCode(UUID id, UUID userId, CodePurpose purpose, byte[] codeHash, Instant now, Instant expiresAt) {
        super(id);
        this.userId = Objects.requireNonNull(userId, "userId");
        this.purpose = Objects.requireNonNull(purpose, "purpose");
        this.codeHash = Objects.requireNonNull(codeHash, "codeHash").clone();
        this.createdAt = Objects.requireNonNull(now, "now");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
    }

    /**
     * Checks an entered code. A wrong attempt is recorded; a correct one consumes the code.
     *
     * @param candidateHash the HMAC of the entered code
     * @param maxAttempts the allowed wrong attempts
     * @param now the current time
     * @return the result
     */
    public CodeCheck use(byte[] candidateHash, int maxAttempts, Instant now) {
        if (consumedAt != null) {
            return CodeCheck.EXPIRED;
        }
        CodeCheck result = CodeCheck.evaluate(codeHash, candidateHash, attempts, maxAttempts, expiresAt, now);
        if (result == CodeCheck.ACCEPTED) {
            consumedAt = now;
        } else {
            attempts = (short) Math.min(Short.MAX_VALUE, attempts + 1);
        }
        return result;
    }

    /**
     * Retires the code without using it, for example because a newer one was sent.
     *
     * @param now the current time
     */
    public void retire(Instant now) {
        if (consumedAt == null) {
            consumedAt = now;
        }
    }

    /** @return the account it is for */
    public UUID userId() {
        return userId;
    }

    /** @return what it is for */
    public CodePurpose purpose() {
        return purpose;
    }

    /** @return when it was used or retired, or {@code null} */
    public Instant consumedAt() {
        return consumedAt;
    }
}
