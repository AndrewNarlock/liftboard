package com.liftboard.auth.service;

import com.liftboard.auth.domain.AuthIdentity;
import com.liftboard.auth.domain.AuthProvider;
import com.liftboard.auth.repository.AuthIdentityRepository;
import com.liftboard.auth.service.SocialTokenVerifier.VerifiedIdentity;
import com.liftboard.common.audit.AuditEvent;
import com.liftboard.common.audit.AuditLog;
import com.liftboard.common.email.SupportContact;
import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.id.Ids;
import com.liftboard.common.ratelimit.RateLimiter;
import com.liftboard.common.web.ClientInfo;
import com.liftboard.users.domain.Division;
import com.liftboard.users.service.NewAccount;
import com.liftboard.users.service.UserAccount;
import com.liftboard.users.service.UserAccounts;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sign in with Apple or Google (docs/adr/0006).
 *
 * <p>A returning user is signed in straight away. A new user is asked for the profile fields we
 * need (username, birth date, division) before the account is created: the first call answers
 * {@link Outcome#PROFILE_REQUIRED}, and the app calls again with the same ID token plus the
 * profile. A social login is never attached to an existing password account with the same email.
 */
@Service
public class SocialSignInService {

    private final SocialTokenVerifier verifier;
    private final AuthIdentityRepository identities;
    private final UserAccounts accounts;
    private final SessionService sessions;
    private final RateLimiter rateLimiter;
    private final AuditLog audit;
    private final SupportContact support;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param verifier checks ID tokens
     * @param identities sign-in methods
     * @param accounts finds and creates accounts
     * @param sessions starts sessions
     * @param rateLimiter limits attempts
     * @param audit records new accounts
     * @param support named in the suspended message, for appeals
     * @param clock the application clock
     */
    public SocialSignInService(SocialTokenVerifier verifier, AuthIdentityRepository identities,
            UserAccounts accounts, SessionService sessions, RateLimiter rateLimiter, AuditLog audit,
            SupportContact support, Clock clock) {
        this.verifier = verifier;
        this.identities = identities;
        this.accounts = accounts;
        this.sessions = sessions;
        this.rateLimiter = rateLimiter;
        this.audit = audit;
        this.support = support;
        this.clock = clock;
    }

    /**
     * Signs in, or signs up, with a provider's ID token.
     *
     * @param provider Apple or Google
     * @param idToken the ID token from the provider's SDK
     * @param rawNonce the nonce the app generated for this sign-in
     * @param profile the new account's details, or {@code null} on the first call
     * @param deviceName a short description of the device, or {@code null}
     * @param client the caller's device
     * @return either a session, or a request for profile details
     * @throws ApiException {@code UNAUTHENTICATED} if the token fails a check or its email is not
     *     verified; {@code CONFLICT} if a password account already uses the email;
     *     {@code VALIDATION_FAILED} for an unacceptable username or birth date
     */
    @Transactional
    public Result signIn(AuthProvider provider, String idToken, String rawNonce, NewProfile profile,
            String deviceName, ClientInfo client) {
        rateLimiter.consume(AuthRateLimits.SOCIAL_PER_IP, client.ipAddress());
        VerifiedIdentity person = verifier.verify(provider, idToken, rawNonce);
        String device = deviceName != null ? deviceName : client.userAgent();
        Instant now = clock.instant();

        Optional<AuthIdentity> known = identities.findByProviderAndProviderSubject(provider, person.subject());
        Optional<UserAccount> knownAccount = known.flatMap(i -> accounts.findLive(i.userId()));
        if (knownAccount.isPresent()) {
            if (knownAccount.get().banned()) {
                throw LoginService.suspended(support);
            }
            AuthIdentity identity = known.get();
            identity.markUsed(now);
            identities.save(identity);
            return Result.signedIn(sessions.start(identity.userId(), device));
        }

        if (person.email() == null || !person.emailVerified()) {
            throw new ApiException(ErrorCode.UNAUTHENTICATED,
                    "Your account's email address is not verified with the provider.");
        }
        if (accounts.findLiveByEmail(person.email()).isPresent()) {
            throw new ApiException(ErrorCode.CONFLICT,
                    "An account with this email already exists. Sign in with your email and password.");
        }
        if (profile == null) {
            return Result.profileRequired(person.email());
        }

        UserAccount account = accounts.create(
                new NewAccount(person.email(), profile.username(), profile.birthDate(), profile.division()), now);
        identities.save(AuthIdentity.social(Ids.newId(clock), account.id(), provider, person.subject(), now));
        audit.record(AuditEvent.ACCOUNT_CREATED, account.id(), account.id().toString(), client.ipAddress(),
                Map.of("provider", provider.name()));
        return Result.signedIn(sessions.start(account.id(), device));
    }

    /** What happened. */
    public enum Outcome {
        /** The user is signed in; the result holds the session. */
        SIGNED_IN,
        /** The person is new; call again with a profile. */
        PROFILE_REQUIRED
    }

    /**
     * Profile fields a new social user must provide.
     *
     * @param username the requested username
     * @param birthDate the birth date; must be 18 or older
     * @param division the division
     */
    public record NewProfile(String username, LocalDate birthDate, Division division) {
    }

    /**
     * The outcome of a social sign-in.
     *
     * @param outcome what happened
     * @param session the session when signed in, otherwise {@code null}
     * @param email the provider's email when a profile is required, otherwise {@code null}
     */
    public record Result(Outcome outcome, AuthSession session, String email) {

        static Result signedIn(AuthSession session) {
            return new Result(Outcome.SIGNED_IN, session, null);
        }

        static Result profileRequired(String email) {
            return new Result(Outcome.PROFILE_REQUIRED, null, email);
        }
    }
}
