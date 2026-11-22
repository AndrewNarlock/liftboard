package com.liftboard.auth.service;

import com.liftboard.auth.domain.AuthIdentity;
import com.liftboard.auth.domain.AuthProvider;
import com.liftboard.auth.domain.CodeCheck;
import com.liftboard.auth.domain.CodePurpose;
import com.liftboard.auth.domain.OneTimeCode;
import com.liftboard.auth.domain.PasswordPolicy;
import com.liftboard.auth.domain.RevokeReason;
import com.liftboard.auth.repository.AuthIdentityRepository;
import com.liftboard.auth.repository.OneTimeCodeRepository;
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
import com.liftboard.users.service.UserAccount;
import com.liftboard.users.service.UserAccounts;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Forgotten-password flow with an emailed 6-digit code.
 *
 * <p>Asking for a code always gets the same answer. A successful reset signs out every device and
 * emails the owner, so an unexpected reset is noticed.
 */
@Service
public class PasswordResetService {

    static final String CODE_PURPOSE = "password-reset";

    private final UserAccounts accounts;
    private final AuthIdentityRepository identities;
    private final OneTimeCodeRepository oneTimeCodes;
    private final SessionService sessions;
    private final PasswordEncoder passwordEncoder;
    private final Codes codes;
    private final Mailer mailer;
    private final LoginThrottle throttle;
    private final RateLimiter rateLimiter;
    private final AuditLog audit;
    private final AuthProperties properties;
    private final TransactionTemplate transactions;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param accounts finds the account
     * @param identities finds and updates the password
     * @param oneTimeCodes stores codes
     * @param sessions signs out every device after a reset
     * @param passwordEncoder hashes the new password
     * @param codes makes and hashes codes
     * @param mailer sends codes and notices
     * @param throttle cleared after a reset, so the owner can sign in at once
     * @param rateLimiter limits attempts
     * @param audit records resets
     * @param properties code lifetime and attempt limit
     * @param transactionManager runs each step in its own transaction
     * @param clock the application clock
     */
    public PasswordResetService(UserAccounts accounts, AuthIdentityRepository identities,
            OneTimeCodeRepository oneTimeCodes, SessionService sessions, PasswordEncoder passwordEncoder, Codes codes,
            Mailer mailer, LoginThrottle throttle, RateLimiter rateLimiter, AuditLog audit, AuthProperties properties,
            PlatformTransactionManager transactionManager, Clock clock) {
        this.accounts = accounts;
        this.identities = identities;
        this.oneTimeCodes = oneTimeCodes;
        this.sessions = sessions;
        this.passwordEncoder = passwordEncoder;
        this.codes = codes;
        this.mailer = mailer;
        this.throttle = throttle;
        this.rateLimiter = rateLimiter;
        this.audit = audit;
        this.properties = properties;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /**
     * Emails a reset code if the address has a password account. Says nothing either way.
     *
     * @param email the address
     * @param client the caller's device
     */
    public void request(String email, ClientInfo client) {
        String normalized = Text.normalizeEmail(email);
        rateLimiter.consume(AuthRateLimits.RESET_PER_IP, client.ipAddress());
        rateLimiter.consume(AuthRateLimits.RESET_PER_EMAIL, normalized);
        String code = codes.newCode();
        transactions.executeWithoutResult(status -> {
            Optional<UserAccount> account = accounts.findLiveByEmail(normalized);
            if (account.isEmpty()) {
                return;
            }
            UserAccount user = account.get();
            if (identities.findByUserIdAndProvider(user.id(), AuthProvider.PASSWORD).isEmpty()) {
                mailer.send(AuthEmails.passwordResetForSocialAccount(user.email()));
                return;
            }
            Instant now = clock.instant();
            // Retire the previous code first and flush, so the "one live code" index is never violated.
            oneTimeCodes.findLive(user.id(), CodePurpose.PASSWORD_RESET).ifPresent(old -> {
                old.retire(now);
                oneTimeCodes.saveAndFlush(old);
            });
            oneTimeCodes.save(new OneTimeCode(Ids.newId(clock), user.id(), CodePurpose.PASSWORD_RESET,
                    codes.hash(CODE_PURPOSE, user.id().toString(), code), now, now.plus(properties.codeTtl())));
            mailer.send(AuthEmails.passwordResetCode(user.email(), code, properties.codeTtl()));
        });
    }

    /**
     * Sets a new password with an emailed code, then signs out every device.
     *
     * @param email the address
     * @param code the 6-digit code
     * @param newPassword the new password
     * @param client the caller's device
     * @throws ApiException {@code VALIDATION_FAILED} if the new password is not acceptable;
     *     {@code INVALID_CODE} if the code is wrong, expired or used up (also when the email has no
     *     account, so nothing is revealed)
     */
    public void confirm(String email, String code, String newPassword, ClientInfo client) {
        String normalized = Text.normalizeEmail(email);
        rateLimiter.consume(AuthRateLimits.CODE_ENTRY_PER_IP, client.ipAddress());
        // Checked before the account is looked up, so the answer does not depend on whether it exists.
        PasswordPolicy.problemWith(newPassword, normalized, null).ifPresent(problem -> {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "One or more fields are invalid.",
                    List.of(new FieldViolation("newPassword", problem)), null);
        });
        String newHash = passwordEncoder.encode(newPassword);

        CodeCheck result = transactions.execute(status -> {
            Optional<UserAccount> account = accounts.findLiveByEmail(normalized);
            if (account.isEmpty()) {
                return CodeCheck.WRONG;
            }
            UserAccount user = account.get();
            OneTimeCode live = oneTimeCodes.findLive(user.id(), CodePurpose.PASSWORD_RESET).orElse(null);
            if (live == null) {
                return CodeCheck.WRONG;
            }
            Instant now = clock.instant();
            CodeCheck check = live.use(codes.hash(CODE_PURPOSE, user.id().toString(), code),
                    properties.codeMaxAttempts(), now);
            if (check != CodeCheck.ACCEPTED) {
                return check;
            }
            AuthIdentity identity = identities.findByUserIdAndProvider(user.id(), AuthProvider.PASSWORD)
                    .orElseThrow(() -> new IllegalStateException("reset code issued without a password identity"));
            identity.changePassword(newHash);
            sessions.revokeAll(user.id(), RevokeReason.PASSWORD_RESET);
            audit.record(AuditEvent.PASSWORD_RESET, user.id(), user.id().toString(), client.ipAddress(), Map.of());
            mailer.send(AuthEmails.passwordChanged(user.email()));
            return check;
        });
        if (result != CodeCheck.ACCEPTED) {
            throw SignupService.invalidCode(result == null ? CodeCheck.WRONG : result);
        }
        throttle.recordSuccess(normalized);
    }
}
