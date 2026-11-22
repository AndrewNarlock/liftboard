package com.liftboard.auth.service;

import com.liftboard.auth.domain.AuthIdentity;
import com.liftboard.auth.domain.CodeCheck;
import com.liftboard.auth.domain.PasswordPolicy;
import com.liftboard.auth.domain.PendingSignup;
import com.liftboard.auth.repository.AuthIdentityRepository;
import com.liftboard.auth.repository.PendingSignupRepository;
import com.liftboard.common.audit.AuditEvent;
import com.liftboard.common.audit.AuditLog;
import com.liftboard.common.email.Mailer;
import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.error.FieldViolation;
import com.liftboard.common.id.Ids;
import com.liftboard.common.ratelimit.RateLimiter;
import com.liftboard.common.text.Text;
import com.liftboard.common.web.ClientInfo;
import com.liftboard.users.domain.Division;
import com.liftboard.users.service.NewAccount;
import com.liftboard.users.service.UserAccount;
import com.liftboard.users.service.UserAccounts;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Email and password signup in two steps (docs/adr/0006).
 *
 * <ol>
 *   <li>{@link #start}: checks the fields, stores a pending signup with the password already
 *       hashed, and emails a 6-digit code. If the email already has an account, that owner gets a
 *       "someone tried to sign up" email instead. The response is the same either way.
 *   <li>{@link #verify}: the code creates the account and signs the user in.
 * </ol>
 */
@Service
public class SignupService {

    static final String CODE_PURPOSE = "signup";

    private final PendingSignupRepository pending;
    private final AuthIdentityRepository identities;
    private final UserAccounts accounts;
    private final SessionService sessions;
    private final PasswordEncoder passwordEncoder;
    private final Codes codes;
    private final Mailer mailer;
    private final RateLimiter rateLimiter;
    private final AuditLog audit;
    private final AuthProperties properties;
    private final TransactionTemplate transactions;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param pending pending signups
     * @param identities sign-in methods
     * @param accounts creates the account
     * @param sessions signs the new user in
     * @param passwordEncoder hashes passwords with Argon2id
     * @param codes makes and hashes codes
     * @param mailer sends the code
     * @param rateLimiter limits attempts
     * @param audit records new accounts
     * @param properties code lifetime and attempt limit
     * @param transactionManager runs each step in its own transaction
     * @param clock the application clock
     */
    public SignupService(PendingSignupRepository pending, AuthIdentityRepository identities, UserAccounts accounts,
            SessionService sessions, PasswordEncoder passwordEncoder, Codes codes, Mailer mailer,
            RateLimiter rateLimiter, AuditLog audit, AuthProperties properties,
            PlatformTransactionManager transactionManager, Clock clock) {
        this.pending = pending;
        this.identities = identities;
        this.accounts = accounts;
        this.sessions = sessions;
        this.passwordEncoder = passwordEncoder;
        this.codes = codes;
        this.mailer = mailer;
        this.rateLimiter = rateLimiter;
        this.audit = audit;
        this.properties = properties;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /**
     * Starts a signup.
     *
     * @param email the email address to verify
     * @param password the chosen password
     * @param username the requested username
     * @param birthDate the birth date
     * @param division the division
     * @param client the caller's device
     * @throws ApiException {@code VALIDATION_FAILED} if a field is not acceptable (never because
     *     the email has an account); {@code RATE_LIMITED} when called too often
     */
    public void start(String email, String password, String username, LocalDate birthDate, Division division,
            ClientInfo client) {
        String normalized = Text.normalizeEmail(email);
        rateLimiter.consume(AuthRateLimits.SIGNUP_PER_IP, client.ipAddress());
        rateLimiter.consume(AuthRateLimits.SIGNUP_PER_EMAIL, normalized);

        List<FieldViolation> problems = new ArrayList<>(accounts.validateNewAccount(username, birthDate));
        PasswordPolicy.problemWith(password, normalized, username)
                .ifPresent(p -> problems.add(new FieldViolation("password", p)));
        if (!problems.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "One or more fields are invalid.", problems, null);
        }

        // Hash before checking whether the email exists, so both paths take the same time.
        String passwordHash = passwordEncoder.encode(password);
        Optional<UserAccount> existing = accounts.findLiveByEmail(normalized);
        if (existing.isPresent()) {
            mailer.send(AuthEmails.signupAttemptOnExistingAccount(existing.get().email()));
            return;
        }
        String code = codes.newCode();
        Instant now = clock.instant();
        transactions.executeWithoutResult(status -> {
            pending.deleteByEmail(normalized);
            pending.save(new PendingSignup(Ids.newId(clock), normalized, username, passwordHash, birthDate, division,
                    codes.hash(CODE_PURPOSE, normalized, code), now, now.plus(properties.codeTtl())));
            mailer.send(AuthEmails.signupCode(normalized, code, properties.codeTtl()));
        });
    }

    /**
     * Sends a new code for a pending signup. Does nothing, and says nothing, if there is none.
     *
     * @param email the address used to sign up
     * @param client the caller's device
     */
    public void resend(String email, ClientInfo client) {
        String normalized = Text.normalizeEmail(email);
        rateLimiter.consume(AuthRateLimits.SIGNUP_PER_IP, client.ipAddress());
        rateLimiter.consume(AuthRateLimits.SIGNUP_PER_EMAIL, normalized);
        String code = codes.newCode();
        transactions.executeWithoutResult(status -> pending.findByEmail(normalized).ifPresent(signup -> {
            Instant now = clock.instant();
            signup.replaceCode(codes.hash(CODE_PURPOSE, normalized, code), now, now.plus(properties.codeTtl()));
            mailer.send(AuthEmails.signupCode(signup.email(), code, properties.codeTtl()));
        }));
    }

    /**
     * Finishes a signup with the emailed code: creates the account and signs the user in.
     *
     * @param email the address used to sign up
     * @param code the 6-digit code
     * @param deviceName a short description of the device, or {@code null}
     * @param client the caller's device
     * @return the new session
     * @throws ApiException {@code INVALID_CODE} if there is no pending signup or the code is wrong,
     *     expired or used up; {@code VALIDATION_FAILED} or {@code CONFLICT} if the username or email
     *     was taken while the code was in the inbox
     */
    public AuthSession verify(String email, String code, String deviceName, ClientInfo client) {
        String normalized = Text.normalizeEmail(email);
        rateLimiter.consume(AuthRateLimits.CODE_ENTRY_PER_IP, client.ipAddress());

        // Step 1, in its own transaction so a wrong attempt is counted even though the request fails.
        Attempt attempt = transactions.execute(status -> {
            PendingSignup signup = pending.findByEmail(normalized).orElse(null);
            if (signup == null) {
                return new Attempt(CodeCheck.WRONG, null);
            }
            CodeCheck result = signup.check(codes.hash(CODE_PURPOSE, normalized, code),
                    properties.codeMaxAttempts(), clock.instant());
            if (result == CodeCheck.ACCEPTED) {
                pending.delete(signup);
                return new Attempt(result, signup);
            }
            return new Attempt(result, null);
        });
        if (attempt == null || attempt.result() != CodeCheck.ACCEPTED) {
            throw invalidCode(attempt == null ? CodeCheck.WRONG : attempt.result());
        }

        // Step 2: create the account, add the password, sign in. All or nothing.
        PendingSignup signup = attempt.signup();
        return transactions.execute(status -> {
            Instant now = clock.instant();
            UserAccount account = accounts.create(
                    new NewAccount(signup.email(), signup.username(), signup.birthDate(), signup.division()), now);
            identities.save(AuthIdentity.password(Ids.newId(clock), account.id(), signup.passwordHash(), now));
            audit.record(AuditEvent.ACCOUNT_CREATED, account.id(), account.id().toString(), client.ipAddress(),
                    Map.of("provider", "PASSWORD"));
            return sessions.start(account.id(), deviceName != null ? deviceName : client.userAgent());
        });
    }

    /**
     * Tells the signup form whether a username can be registered.
     *
     * @param username the requested username
     * @param client the caller's device
     * @return why it cannot be used, or empty if it is free
     */
    public Optional<String> usernameProblem(String username, ClientInfo client) {
        rateLimiter.consume(AuthRateLimits.USERNAME_CHECK_PER_IP, client.ipAddress());
        return accounts.usernameProblem(username);
    }

    static ApiException invalidCode(CodeCheck result) {
        String message = switch (result) {
            case EXPIRED -> "This code has expired. Ask for a new one.";
            case TOO_MANY_ATTEMPTS -> "Too many wrong attempts. Ask for a new code.";
            default -> "That code is not right. Check the email and try again.";
        };
        return new ApiException(ErrorCode.INVALID_CODE, message);
    }

    private record Attempt(CodeCheck result, PendingSignup signup) {
    }
}
