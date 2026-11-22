package com.liftboard.auth.domain;

import com.liftboard.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * One refresh token, stored only as its SHA-256 hash (docs/PLAN.md section 7).
 *
 * <p>Tokens belong to a family that starts at sign-in. Each refresh marks the presented token used
 * and issues the next one in the same family. If a used token is presented again, someone else has
 * a copy, so the whole family is revoked.
 */
@Entity
@Table(name = "refresh_tokens")
public class RefreshToken extends BaseEntity {

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "family_id", nullable = false, updatable = false)
    private UUID familyId;

    @Column(name = "token_hash", nullable = false, updatable = false)
    private byte[] tokenHash;

    @Column(name = "device_info", updatable = false)
    private String deviceInfo;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "revoke_reason")
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    private RevokeReason revokeReason;

    /** For JPA only. */
    protected RefreshToken() {
    }

    /**
     * Creates a token record.
     *
     * @param id the new id
     * @param userId the account
     * @param familyId the family (a new random id at sign-in, then inherited on each refresh)
     * @param tokenHash the SHA-256 of the token
     * @param deviceInfo a short description of the device, or {@code null}
     * @param now the current time
     * @param expiresAt when it expires
     */
    public RefreshToken(UUID id, UUID userId, UUID familyId, byte[] tokenHash, String deviceInfo, Instant now,
            Instant expiresAt) {
        super(id);
        this.userId = Objects.requireNonNull(userId, "userId");
        this.familyId = Objects.requireNonNull(familyId, "familyId");
        if (tokenHash == null || tokenHash.length != 32) {
            throw new IllegalArgumentException("tokenHash must be a SHA-256 hash");
        }
        this.tokenHash = tokenHash.clone();
        this.deviceInfo = deviceInfo;
        this.createdAt = Objects.requireNonNull(now, "now");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
    }

    /**
     * Returns whether this token may be exchanged now.
     *
     * @param now the current time
     * @return {@code true} if it is not used, not revoked and not expired
     */
    public boolean isActive(Instant now) {
        return usedAt == null && revokedAt == null && now.isBefore(expiresAt);
    }

    /**
     * Returns whether presenting this token now means it was stolen: it was already exchanged, and
     * its family has not been revoked for another reason.
     *
     * @return {@code true} if this is a reuse of a rotated token
     */
    public boolean isReplay() {
        return usedAt != null && revokedAt == null;
    }

    /** @return the account */
    public UUID userId() {
        return userId;
    }

    /** @return the family */
    public UUID familyId() {
        return familyId;
    }

    /** @return the device description, or {@code null} */
    public String deviceInfo() {
        return deviceInfo;
    }

    /** @return when it was issued */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return when it expires */
    public Instant expiresAt() {
        return expiresAt;
    }

    /** @return when it was exchanged, or {@code null} */
    public Instant usedAt() {
        return usedAt;
    }

    /** @return when it was revoked, or {@code null} */
    public Instant revokedAt() {
        return revokedAt;
    }

    /** @return why it was revoked, or {@code null} */
    public RevokeReason revokeReason() {
        return revokeReason;
    }
}
