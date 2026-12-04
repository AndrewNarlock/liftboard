package com.liftboard.auth.service;

import com.liftboard.auth.domain.AuthIdentity;
import com.liftboard.auth.domain.AuthProvider;
import com.liftboard.auth.domain.PasswordPolicy;
import com.liftboard.auth.repository.AuthIdentityRepository;
import com.liftboard.common.crypto.Hashing;
import com.liftboard.common.email.SupportContact;
import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.ratelimit.RateLimiter;
import com.liftboard.common.text.Text;
import com.liftboard.common.web.ClientInfo;
import com.liftboard.users.service.UserAccount;
import com.liftboard.users.service.UserAccounts;
import java.time.Clock;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Email and password login.
 *
 * <p>A wrong email and a wrong password get the same answer, and an unknown email still runs a
 * full Argon2id check against a dummy hash, so neither the response nor its timing reveals whether
 * an account exists. Repeated failures for one email trigger exponential back-off
 * ({@link LoginThrottle}); repeated attempts from one IP hit a rate limit.
 */
@Service
public class LoginService {

    private final UserAccounts accounts;
    private final AuthIdentityRepository identities;
    private final SessionService sessions;
    private final PasswordEncoder passwordEncoder;
    private final LoginThrottle throttle;
    private final RateLimiter rateLimiter;
    private final SupportContact support;
    private final Clock clock;
    private final String dummyHash;

    /**
     * Creates the service.
     *
     * @param accounts finds the account
     * @param identities finds the password hash
     * @param sessions starts the session
     * @param passwordEncoder checks passwords
     * @param throttle per-email back-off
     * @param rateLimiter per-IP limit
     * @param support named in the suspended message, for appeals
     * @param clock the application clock
     */
    public LoginService(UserAccounts accounts, AuthIdentityRepository identities, SessionService sessions,
            PasswordEncoder passwordEncoder, LoginThrottle throttle, RateLimiter rateLimiter, SupportContact support,
            Clock clock) {
        this.accounts = accounts;
        this.identities = identities;
        this.sessions = sessions;
        this.passwordEncoder = passwordEncoder;
        this.throttle = throttle;
        this.rateLimiter = rateLimiter;
        this.support = support;
        this.clock = clock;
        // A real hash of a random value, made once, so an unknown email costs the same as a known one.
        this.dummyHash = passwordEncoder.encode(Hashing.randomToken(24));
    }

    /**
     * Signs in with email and password.
     *
     * @param email the email address
     * @param password the password
     * @param deviceName a short description of the device, or {@code null}
     * @param client the caller's device
     * @return the new session
     * @throws ApiException {@code INVALID_CREDENTIALS} if the email and password do not match an
     *     account; {@code RATE_LIMITED} while backing off
     */
    @Transactional
    public AuthSession login(String email, String password, String deviceName, ClientInfo client) {
        String normalized = Text.normalizeEmail(email);
        rateLimiter.consume(AuthRateLimits.LOGIN_PER_IP, client.ipAddress());
        throttle.checkAllowed(normalized);

        Optional<UserAccount> account = accounts.findLiveByEmail(normalized);
        Optional<AuthIdentity> identity = account
                .flatMap(a -> identities.findByUserIdAndProvider(a.id(), AuthProvider.PASSWORD));
        boolean tooLong = password == null
                || password.codePointCount(0, password.length()) > PasswordPolicy.MAX_LENGTH;
        String hash = identity.map(AuthIdentity::passwordHash).orElse(dummyHash);
        boolean matches = !tooLong && passwordEncoder.matches(password, hash) && identity.isPresent();
        if (!matches) {
            throttle.recordFailure(normalized);
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "The email or password is incorrect.");
        }

        throttle.recordSuccess(normalized);
        if (account.get().banned()) {
            // Only someone who knows the password learns that the account is banned.
            throw suspended(support);
        }
        AuthIdentity found = identity.get();
        found.markUsed(clock.instant());
        if (passwordEncoder.upgradeEncoding(found.passwordHash())) {
            // The hashing settings were raised since this password was set: re-hash with the new ones.
            found.changePassword(passwordEncoder.encode(password));
        }
        identities.save(found);
        return sessions.start(found.userId(), deviceName != null ? deviceName : client.userAgent());
    }

    /**
     * The error for a banned account that proved who it is. It names the support address, because
     * appeals are by email.
     *
     * @param support where to appeal
     * @return {@code ACCOUNT_SUSPENDED}
     */
    static ApiException suspended(SupportContact support) {
        return new ApiException(ErrorCode.ACCOUNT_SUSPENDED,
                "This account has been suspended for breaking the community rules. " + support.appeal());
    }
}
