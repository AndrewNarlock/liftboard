package com.liftboard.auth.service;

import com.liftboard.auth.domain.StaffRole;
import com.liftboard.auth.domain.Totp;
import com.liftboard.auth.repository.StaffQueries;
import com.liftboard.common.audit.AuditEvent;
import com.liftboard.common.audit.AuditLog;
import com.liftboard.users.service.UserAccount;
import com.liftboard.users.service.UserAccounts;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Who is staff (docs/adr/0016). Granting and revoking happen only from the server's command line
 * ({@link StaffCommandRunner}), never through the API, so no one can promote themselves through a
 * bug in an endpoint.
 */
@Service
public class StaffDirectory {

    /** The issuer name authenticator apps show next to the code. */
    static final String TOTP_ISSUER = "LiftBoard Admin";

    private final UserAccounts accounts;
    private final StaffQueries staff;
    private final TotpCipher cipher;
    private final AccessGate gate;
    private final AuditLog audit;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    /**
     * Creates the service.
     *
     * @param accounts finds the account by username
     * @param staff staff records
     * @param cipher encrypts the new TOTP secret
     * @param gate forgets the cached role of a changed account
     * @param audit records every change
     * @param clock the application clock
     */
    public StaffDirectory(UserAccounts accounts, StaffQueries staff, TotpCipher cipher, AccessGate gate,
            AuditLog audit, Clock clock) {
        this.accounts = accounts;
        this.staff = staff;
        this.cipher = cipher;
        this.gate = gate;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * Makes an account staff with a new TOTP secret, or gives an existing staff member a new role
     * and secret (the old authenticator entry stops working).
     *
     * @param username the account's username
     * @param role the role
     * @return the secret to put in an authenticator app; shown once, never stored in the clear
     * @throws IllegalArgumentException if there is no live, unbanned account with that username
     */
    @Transactional
    public StaffGrant grant(String username, StaffRole role) {
        UserAccount account = accounts.findLiveByUsername(username).filter(a -> !a.banned())
                .orElseThrow(() -> new IllegalArgumentException("No live, unbanned account is called " + username));
        byte[] secret = Totp.newSecret(random);
        staff.upsert(account.id(), role, cipher.encrypt(secret), clock.instant());
        gate.forget(account.id());
        audit.record(AuditEvent.STAFF_GRANTED, null, account.id().toString(), null, Map.of("role", role.name()));
        return new StaffGrant(account.username(), role, Totp.base32(secret),
                Totp.otpauthUri(TOTP_ISSUER, account.username(), secret));
    }

    /**
     * Takes away an account's staff role. Its staff tokens stop working within the access-check
     * cache time.
     *
     * @param username the account's username
     * @return {@code true} if it was staff
     * @throws IllegalArgumentException if there is no live account with that username
     */
    @Transactional
    public boolean revoke(String username) {
        UserAccount account = accounts.findLiveByUsername(username)
                .orElseThrow(() -> new IllegalArgumentException("No live account is called " + username));
        boolean removed = staff.delete(account.id());
        gate.forget(account.id());
        if (removed) {
            audit.record(AuditEvent.STAFF_REVOKED, null, account.id().toString(), null, Map.of());
        }
        return removed;
    }

    /**
     * Reads an account's staff role.
     *
     * @param userId the account
     * @return the role, or empty if it is not staff
     */
    @Transactional(readOnly = true)
    public Optional<StaffRole> roleOf(UUID userId) {
        return staff.role(userId);
    }

    /**
     * A new staff secret.
     *
     * @param username the account
     * @param role the role
     * @param secretBase32 the secret for manual entry in an authenticator app
     * @param otpauthUri the same as a link, for a QR code
     */
    public record StaffGrant(String username, StaffRole role, String secretBase32, String otpauthUri) {

        /** Never prints the secret. */
        @Override
        public String toString() {
            return "StaffGrant[username=" + username + ", role=" + role + "]";
        }
    }
}
