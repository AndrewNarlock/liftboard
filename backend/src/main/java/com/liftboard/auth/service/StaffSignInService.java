package com.liftboard.auth.service;

import com.liftboard.auth.domain.AuthIdentity;
import com.liftboard.auth.domain.AuthProvider;
import com.liftboard.auth.domain.PasswordPolicy;
import com.liftboard.auth.domain.StaffRole;
import com.liftboard.auth.domain.Totp;
import com.liftboard.auth.repository.AuthIdentityRepository;
import com.liftboard.auth.repository.StaffQueries;
import com.liftboard.auth.repository.StaffQueries.StaffRecord;
import com.liftboard.common.audit.AuditEvent;
import com.liftboard.common.audit.AuditLog;
import com.liftboard.common.crypto.Hashing;
import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.id.Ids;
import com.liftboard.common.ratelimit.RateLimit;
import com.liftboard.common.ratelimit.RateLimiter;
import com.liftboard.common.text.Text;
import com.liftboard.common.web.ClientInfo;
import com.liftboard.common.web.StaffTokens;
import com.liftboard.users.service.UserAccount;
import com.liftboard.users.service.UserAccounts;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Signs staff in to the admin page (docs/PLAN.md section 7, docs/adr/0016): the account's email and
 * password plus a TOTP code from an authenticator app.
 *
 * <p>Every failure gets the same answer, whether the email is unknown, the password or code is
 * wrong, the account is not staff, or it is banned, so the endpoint reveals nothing about who is
 * staff. An unknown email still costs a full password hash. Failures back off per email like app
 * sign-in, and the endpoint has its own, stricter per-IP limit. A code works once.
 *
 * <p>The result is a staff token: a 30-minute access token with {@code scope=admin} and the role,
 * and no refresh token. Only admin endpoints accept it.
 */
@Service
public class StaffSignInService {

    private static final Logger log = LoggerFactory.getLogger(StaffSignInService.class);

    /** Admin sign-in attempts per IP address. */
    static final RateLimit STAFF_SIGN_IN_PER_IP = new RateLimit("staff-sign-in-ip", 10, Duration.ofMinutes(15));
    private static final String THROTTLE_PREFIX = "staff:";

    private final UserAccounts accounts;
    private final AuthIdentityRepository identities;
    private final StaffQueries staff;
    private final TotpCipher cipher;
    private final PasswordEncoder passwordEncoder;
    private final LoginThrottle throttle;
    private final RateLimiter rateLimiter;
    private final JwtEncoder encoder;
    private final AuthProperties properties;
    private final AuditLog audit;
    private final Clock clock;
    private final String dummyHash;

    /**
     * Creates the service.
     *
     * @param accounts finds the account
     * @param identities finds the password hash
     * @param staff staff records
     * @param cipher decrypts TOTP secrets
     * @param passwordEncoder checks passwords
     * @param throttle per-email back-off
     * @param rateLimiter per-IP limit
     * @param encoder signs the staff token
     * @param properties issuer, audience and the staff token's lifetime
     * @param audit records sign-ins and failures
     * @param clock the application clock
     */
    public StaffSignInService(UserAccounts accounts, AuthIdentityRepository identities, StaffQueries staff,
            TotpCipher cipher, PasswordEncoder passwordEncoder, LoginThrottle throttle, RateLimiter rateLimiter,
            JwtEncoder encoder, AuthProperties properties, AuditLog audit, Clock clock) {
        this.accounts = accounts;
        this.identities = identities;
        this.staff = staff;
        this.cipher = cipher;
        this.passwordEncoder = passwordEncoder;
        this.throttle = throttle;
        this.rateLimiter = rateLimiter;
        this.encoder = encoder;
        this.properties = properties;
        this.audit = audit;
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode(Hashing.randomToken(24));
    }

    /**
     * Signs a staff member in.
     *
     * @param email the account's email
     * @param password the account's password
     * @param code the current six-digit code from the authenticator app
     * @param client the caller's device
     * @return the staff session
     * @throws ApiException {@code INVALID_CREDENTIALS} for any failure; {@code RATE_LIMITED} while
     *     backing off or past the per-IP limit
     */
    // A failure is written to the audit log even though the request fails, so it must commit.
    @Transactional(noRollbackFor = ApiException.class)
    public StaffSession signIn(String email, String password, String code, ClientInfo client) {
        String throttleKey = THROTTLE_PREFIX + Text.normalizeEmail(email);
        rateLimiter.consume(STAFF_SIGN_IN_PER_IP, client.ipAddress());
        throttle.checkAllowed(throttleKey);

        Instant now = clock.instant();
        Optional<UserAccount> account = accounts.findLiveByEmail(email == null ? "" : email);
        Optional<AuthIdentity> identity = account
                .flatMap(a -> identities.findByUserIdAndProvider(a.id(), AuthProvider.PASSWORD));
        boolean tooLong = password == null
                || password.codePointCount(0, password.length()) > PasswordPolicy.MAX_LENGTH;
        String hash = identity.map(AuthIdentity::passwordHash).orElse(dummyHash);
        boolean passwordOk = !tooLong && passwordEncoder.matches(password, hash) && identity.isPresent();
        Optional<StaffRecord> member = account.flatMap(a -> staff.find(a.id()));

        OptionalLong step = OptionalLong.empty();
        if (passwordOk && member.isPresent() && !account.get().banned()) {
            StaffRecord record = member.get();
            byte[] secret = readableSecret(record);
            if (secret != null) {
                step = Totp.matchingStep(secret, code, now, record.lastTotpStep());
            }
        }
        if (step.isEmpty() || !staff.claimStep(member.get().userId(), step.getAsLong())) {
            throttle.recordFailure(throttleKey);
            member.ifPresent(m -> audit.record(AuditEvent.STAFF_SIGN_IN_FAILED, null, m.userId().toString(),
                    client.ipAddress(), Map.of()));
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "The email, password or code is incorrect.");
        }

        throttle.recordSuccess(throttleKey);
        StaffRecord record = member.get();
        audit.record(AuditEvent.STAFF_SIGNED_IN, record.userId(), record.userId().toString(), client.ipAddress(),
                Map.of("role", record.role().name()));
        return issue(record.userId(), account.get().username(), record.role(), now);
    }

    /**
     * Decrypts a staff member's TOTP secret, or returns {@code null} if it cannot be read: the
     * server's HMAC key changed since the role was granted. Sign-in then fails like any wrong code,
     * and the log says how to fix it.
     */
    private byte[] readableSecret(StaffRecord record) {
        try {
            return cipher.decrypt(record.encryptedSecret());
        } catch (IllegalStateException e) {
            log.error("The TOTP secret of staff member {} cannot be decrypted; the server's HMAC key changed since "
                    + "the role was granted. Grant the role again to issue a new secret.", record.userId());
            return null;
        }
    }

    private StaffSession issue(UUID userId, String username, StaffRole role, Instant now) {
        Instant expires = now.plus(properties.staffTokenTtl());
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .audience(List.of(properties.audience()))
                .subject(userId.toString())
                .issuedAt(now)
                .expiresAt(expires)
                .id(Ids.newId(clock).toString())
                .claim(StaffTokens.SCOPE_CLAIM, StaffTokens.STAFF_SCOPE)
                .claim(StaffTokens.ROLE_CLAIM, role.name())
                .build();
        String token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
        return new StaffSession(token, expires, username, role);
    }

    /**
     * A signed-in staff member.
     *
     * @param accessToken the staff token
     * @param expiresAt when it stops working
     * @param username the staff member's username
     * @param role their role
     */
    public record StaffSession(String accessToken, Instant expiresAt, String username, StaffRole role) {

        /** Never prints the token. */
        @Override
        public String toString() {
            return "StaffSession[username=" + username + ", role=" + role + "]";
        }
    }
}
