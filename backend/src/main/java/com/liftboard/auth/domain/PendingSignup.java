package com.liftboard.auth.domain;

import com.liftboard.common.persistence.BaseEntity;
import com.liftboard.users.domain.Division;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * A signup waiting for its emailed code (docs/adr/0006). The account is created only when the code
 * is entered, so nobody can claim an email address they cannot read. The password is already
 * hashed; the code is stored only as an HMAC.
 */
@Entity
@Table(name = "signup_requests")
public class PendingSignup extends BaseEntity {

    @Column(name = "email", nullable = false)
    private String email;

    @Column(name = "username", nullable = false)
    private String username;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "birth_date", nullable = false)
    private LocalDate birthDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "division", nullable = false)
    private Division division;

    @Column(name = "code_hash", nullable = false)
    private byte[] codeHash;

    @Column(name = "attempts", nullable = false)
    private short attempts;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    /** For JPA only. */
    protected PendingSignup() {
    }

    /**
     * Creates a pending signup.
     *
     * @param id the new id
     * @param email the email to verify
     * @param username the requested username
     * @param passwordHash the Argon2id hash of the chosen password
     * @param birthDate the birth date
     * @param division the division
     * @param codeHash the HMAC of the emailed code
     * @param now the current time
     * @param expiresAt when the code expires
     */
    public PendingSignup(UUID id, String email, String username, String passwordHash, LocalDate birthDate,
            Division division, byte[] codeHash, Instant now, Instant expiresAt) {
        super(id);
        this.email = Objects.requireNonNull(email, "email");
        this.username = Objects.requireNonNull(username, "username");
        this.passwordHash = Objects.requireNonNull(passwordHash, "passwordHash");
        this.birthDate = Objects.requireNonNull(birthDate, "birthDate");
        this.division = Objects.requireNonNull(division, "division");
        this.codeHash = Objects.requireNonNull(codeHash, "codeHash").clone();
        this.createdAt = Objects.requireNonNull(now, "now");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
    }

    /**
     * Checks an entered code and records a wrong attempt.
     *
     * @param candidateHash the HMAC of the entered code
     * @param maxAttempts the allowed wrong attempts
     * @param now the current time
     * @return the result
     */
    public CodeCheck check(byte[] candidateHash, int maxAttempts, Instant now) {
        CodeCheck result = CodeCheck.evaluate(codeHash, candidateHash, attempts, maxAttempts, expiresAt, now);
        if (result != CodeCheck.ACCEPTED) {
            attempts = (short) Math.min(Short.MAX_VALUE, attempts + 1);
        }
        return result;
    }

    /**
     * Replaces the code with a new one and gives it a fresh expiry and attempt count.
     *
     * @param newCodeHash the HMAC of the new code
     * @param now the current time
     * @param newExpiresAt when the new code expires
     */
    public void replaceCode(byte[] newCodeHash, Instant now, Instant newExpiresAt) {
        this.codeHash = Objects.requireNonNull(newCodeHash, "newCodeHash").clone();
        this.attempts = 0;
        this.createdAt = now;
        this.expiresAt = newExpiresAt;
    }

    /** @return the email being verified */
    public String email() {
        return email;
    }

    /** @return the requested username */
    public String username() {
        return username;
    }

    /** @return the password hash */
    public String passwordHash() {
        return passwordHash;
    }

    /** @return the birth date */
    public LocalDate birthDate() {
        return birthDate;
    }

    /** @return the division */
    public Division division() {
        return division;
    }

    /** @return when the code expires */
    public Instant expiresAt() {
        return expiresAt;
    }

    /** @return wrong attempts so far */
    public int attempts() {
        return attempts;
    }
}
