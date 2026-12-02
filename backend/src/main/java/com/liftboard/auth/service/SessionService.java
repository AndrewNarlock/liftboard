package com.liftboard.auth.service;

import com.liftboard.auth.domain.RefreshToken;
import com.liftboard.auth.domain.RevokeReason;
import com.liftboard.auth.repository.RefreshTokenRepository;
import com.liftboard.common.audit.AuditEvent;
import com.liftboard.common.audit.AuditLog;
import com.liftboard.common.crypto.Hashing;
import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.id.Ids;
import com.liftboard.common.ratelimit.RateLimiter;
import com.liftboard.common.web.ClientInfo;
import com.liftboard.users.service.UserAccounts;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Starts, refreshes and ends sessions (docs/PLAN.md section 7, docs/adr/0006).
 *
 * <p>Refresh tokens are random 256-bit values; only their SHA-256 is stored. Every refresh claims
 * the presented token with one conditional UPDATE and issues the next token in the same family.
 * Presenting an already-claimed token revokes the whole family and is written to the audit log:
 * either the legitimate app or a thief now holds a dead session and must sign in again.
 */
@Service
public class SessionService {

    private static final Logger log = LoggerFactory.getLogger(SessionService.class);
    private static final int REFRESH_TOKEN_BYTES = 32;
    private static final int MAX_DEVICE_INFO = 200;

    private final RefreshTokenRepository tokens;
    private final UserAccounts accounts;
    private final JwtEncoder encoder;
    private final AuthProperties properties;
    private final RateLimiter rateLimiter;
    private final AuditLog audit;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param tokens refresh token records
     * @param accounts checks that the account is still live
     * @param encoder signs access tokens
     * @param properties token lifetimes, issuer and audience
     * @param rateLimiter limits refresh attempts
     * @param audit records token reuse and logout-everywhere
     * @param clock the application clock
     */
    public SessionService(RefreshTokenRepository tokens, UserAccounts accounts, JwtEncoder encoder,
            AuthProperties properties, RateLimiter rateLimiter, AuditLog audit, Clock clock) {
        this.tokens = tokens;
        this.accounts = accounts;
        this.encoder = encoder;
        this.properties = properties;
        this.rateLimiter = rateLimiter;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * Starts a new session (a new refresh token family) for a user who just proved who they are.
     *
     * @param userId the account
     * @param deviceInfo a short description of the device, or {@code null}
     * @return the tokens
     */
    @Transactional
    public AuthSession start(UUID userId, String deviceInfo) {
        return issue(userId, Ids.newId(clock), deviceInfo);
    }

    /**
     * Exchanges a refresh token for a new access and refresh token.
     *
     * @param refreshToken the token the app holds
     * @param client the caller's device
     * @return the new tokens
     * @throws ApiException {@code UNAUTHENTICATED} if the token is unknown, expired, revoked, already
     *     used (which also revokes its family), or belongs to a deleted account
     */
    // A reused token's family is revoked even though the request fails, so the revocation must commit.
    @Transactional(noRollbackFor = ApiException.class)
    public AuthSession refresh(String refreshToken, ClientInfo client) {
        rateLimiter.consume(AuthRateLimits.REFRESH_PER_IP, client.ipAddress());
        Instant now = clock.instant();
        RefreshToken token = find(refreshToken).orElseThrow(SessionService::sessionExpired);

        if (token.isReplay()) {
            revokeForReuse(token, client, now);
            throw sessionExpired();
        }
        if (!token.isActive(now)) {
            throw sessionExpired();
        }
        if (tokens.claim(token.id(), now) != 1) {
            // Another request changed it a moment ago. If that was a logout, the session simply
            // ended; otherwise the same token was exchanged twice, which counts as reuse.
            boolean revoked = tokens.findById(token.id()).map(t -> t.revokedAt() != null).orElse(true);
            if (!revoked) {
                revokeForReuse(token, client, now);
            }
            throw sessionExpired();
        }
        if (accounts.findLive(token.userId()).filter(account -> !account.banned()).isEmpty()) {
            throw sessionExpired();
        }
        return issue(token.userId(), token.familyId(), token.deviceInfo());
    }

    /**
     * Ends the session a refresh token belongs to. Unknown or already-ended tokens are ignored, so
     * logging out twice is not an error.
     *
     * @param refreshToken the token the app holds
     */
    @Transactional
    public void logout(String refreshToken) {
        find(refreshToken).ifPresent(token -> tokens.revokeFamily(token.familyId(), RevokeReason.LOGOUT, clock.instant()));
    }

    /**
     * Ends every session of a user.
     *
     * @param userId the account
     * @param client the caller's device, for the audit log
     */
    @Transactional
    public void logoutEverywhere(UUID userId, ClientInfo client) {
        int revoked = tokens.revokeAllForUser(userId, RevokeReason.LOGOUT_ALL, clock.instant());
        audit.record(AuditEvent.LOGOUT_ALL, userId, userId.toString(), client.ipAddress(), Map.of("sessions", revoked));
    }

    /**
     * Ends every session of a user for a reason other than the user's own request.
     *
     * @param userId the account
     * @param reason why
     * @return how many tokens were revoked
     */
    @Transactional
    public int revokeAll(UUID userId, RevokeReason reason) {
        return tokens.revokeAllForUser(userId, reason, clock.instant());
    }

    /**
     * Lists a user's active sessions, for the data export.
     *
     * @param userId the account
     * @return active refresh tokens (never their values)
     */
    @Transactional(readOnly = true)
    public List<RefreshToken> activeSessions(UUID userId) {
        return tokens.findActiveForUser(userId, clock.instant());
    }

    private AuthSession issue(UUID userId, UUID familyId, String deviceInfo) {
        Instant now = clock.instant();
        String refreshValue = Hashing.randomToken(REFRESH_TOKEN_BYTES);
        Instant refreshExpires = now.plus(properties.refreshTokenTtl());
        tokens.save(new RefreshToken(Ids.newId(clock), userId, familyId, Hashing.sha256(refreshValue),
                trimDeviceInfo(deviceInfo), now, refreshExpires));

        Instant accessExpires = now.plus(properties.accessTokenTtl());
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .audience(List.of(properties.audience()))
                .subject(userId.toString())
                .issuedAt(now)
                .expiresAt(accessExpires)
                .id(Ids.newId(clock).toString())
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String accessToken = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new AuthSession(userId, accessToken, accessExpires, refreshValue, refreshExpires);
    }

    private void revokeForReuse(RefreshToken token, ClientInfo client, Instant now) {
        int revoked = tokens.revokeFamily(token.familyId(), RevokeReason.REUSE, now);
        log.warn("Refresh token reuse detected for user {}; revoked {} tokens", token.userId(), revoked);
        audit.record(AuditEvent.REFRESH_TOKEN_REUSE, token.userId(), token.userId().toString(), client.ipAddress(),
                Map.of("familyId", token.familyId().toString()));
    }

    private Optional<RefreshToken> find(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank() || refreshToken.length() > 200) {
            return Optional.empty();
        }
        return tokens.findByTokenHash(Hashing.sha256(refreshToken));
    }

    private static String trimDeviceInfo(String deviceInfo) {
        if (deviceInfo == null || deviceInfo.isBlank()) {
            return null;
        }
        String trimmed = deviceInfo.strip();
        return trimmed.length() > MAX_DEVICE_INFO ? trimmed.substring(0, MAX_DEVICE_INFO) : trimmed;
    }

    private static ApiException sessionExpired() {
        return new ApiException(ErrorCode.UNAUTHENTICATED, "Your session has ended. Please sign in again.");
    }
}
