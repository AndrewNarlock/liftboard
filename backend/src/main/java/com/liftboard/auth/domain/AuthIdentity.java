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
 * One way a user signs in: a password, or an Apple or Google account. For a password the subject
 * is the user id and the hash is Argon2id; for Apple and Google the subject is the provider's
 * stable user id and there is no hash.
 */
@Entity
@Table(name = "auth_identities")
public class AuthIdentity extends BaseEntity {

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, updatable = false)
    private AuthProvider provider;

    @Column(name = "provider_subject", nullable = false, updatable = false)
    private String providerSubject;

    @Column(name = "password_hash")
    private String passwordHash;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;

    /** For JPA only. */
    protected AuthIdentity() {
    }

    private AuthIdentity(UUID id, UUID userId, AuthProvider provider, String providerSubject, String passwordHash,
            Instant now) {
        super(id);
        this.userId = Objects.requireNonNull(userId, "userId");
        this.provider = Objects.requireNonNull(provider, "provider");
        this.providerSubject = Objects.requireNonNull(providerSubject, "providerSubject");
        this.passwordHash = passwordHash;
        this.createdAt = Objects.requireNonNull(now, "now");
        this.lastUsedAt = now;
    }

    /**
     * Creates a password identity.
     *
     * @param id the new id
     * @param userId the account
     * @param passwordHash an Argon2id hash
     * @param now the current time
     * @return the identity
     */
    public static AuthIdentity password(UUID id, UUID userId, String passwordHash, Instant now) {
        requireArgon2id(passwordHash);
        return new AuthIdentity(id, userId, AuthProvider.PASSWORD, userId.toString(), passwordHash, now);
    }

    /**
     * Creates an Apple or Google identity.
     *
     * @param id the new id
     * @param userId the account
     * @param provider {@link AuthProvider#APPLE} or {@link AuthProvider#GOOGLE}
     * @param subject the provider's stable id for the person
     * @param now the current time
     * @return the identity
     */
    public static AuthIdentity social(UUID id, UUID userId, AuthProvider provider, String subject, Instant now) {
        if (provider == AuthProvider.PASSWORD) {
            throw new IllegalArgumentException("use password() for password identities");
        }
        return new AuthIdentity(id, userId, provider, subject, null, now);
    }

    /**
     * Replaces the password hash.
     *
     * @param newHash an Argon2id hash
     */
    public void changePassword(String newHash) {
        if (provider != AuthProvider.PASSWORD) {
            throw new IllegalStateException("only password identities have a password");
        }
        requireArgon2id(newHash);
        this.passwordHash = newHash;
    }

    /**
     * Records a successful sign-in.
     *
     * @param now the current time
     */
    public void markUsed(Instant now) {
        this.lastUsedAt = now;
    }

    private static void requireArgon2id(String hash) {
        if (hash == null || !hash.startsWith("$argon2id$")) {
            throw new IllegalArgumentException("password hash must be Argon2id");
        }
    }

    /** @return the account */
    public UUID userId() {
        return userId;
    }

    /** @return the provider */
    public AuthProvider provider() {
        return provider;
    }

    /** @return the password hash, or {@code null} for Apple and Google */
    public String passwordHash() {
        return passwordHash;
    }

    /** @return when it was added */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return when it was last used to sign in */
    public Instant lastUsedAt() {
        return lastUsedAt;
    }
}
