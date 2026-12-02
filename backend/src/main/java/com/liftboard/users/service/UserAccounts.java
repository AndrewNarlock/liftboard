package com.liftboard.users.service;

import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.error.FieldViolation;
import com.liftboard.common.id.Ids;
import com.liftboard.common.text.Text;
import com.liftboard.users.domain.AgePolicy;
import com.liftboard.users.domain.User;
import com.liftboard.users.domain.UsernamePolicy;
import com.liftboard.users.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Account lookups and creation, for the auth feature. Profile reads and edits are in
 * {@link ProfileService}.
 */
@Service
public class UserAccounts {

    private final UserRepository users;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param users user records
     * @param clock the application clock
     */
    public UserAccounts(UserRepository users, Clock clock) {
        this.users = users;
        this.clock = clock;
    }

    /**
     * Finds a live account by email, ignoring case.
     *
     * @param email the address
     * @return the account, if any
     */
    @Transactional(readOnly = true)
    public Optional<UserAccount> findLiveByEmail(String email) {
        return users.findLiveByEmail(Text.normalizeEmail(email)).map(UserAccounts::toAccount);
    }

    /**
     * Finds a live account by id.
     *
     * @param id the user id
     * @return the account, or empty if it does not exist or was deleted
     */
    @Transactional(readOnly = true)
    public Optional<UserAccount> findLive(UUID id) {
        return users.findById(id).filter(u -> !u.isDeleted()).map(UserAccounts::toAccount);
    }

    /**
     * Finds a live account by username, ignoring case, whether or not it is banned. For server-side
     * tools such as granting a staff role.
     *
     * @param username the username
     * @return the account, if any
     */
    @Transactional(readOnly = true)
    public Optional<UserAccount> findLiveByUsername(String username) {
        return users.findByUsernameIncludingBanned(username).map(UserAccounts::toAccount);
    }

    /**
     * Checks whether an account may use the API right now: it exists, is not deleted and is not
     * banned. Checked for every access token (docs/adr/0016), so it is one indexed lookup.
     *
     * @param id the user id
     * @return {@code true} if it may
     */
    @Transactional(readOnly = true)
    public boolean isActive(UUID id) {
        return users.isActive(id);
    }

    /**
     * Checks whether a username can be registered.
     *
     * @param username the requested username
     * @return why it cannot, or empty if it is free and valid
     */
    @Transactional(readOnly = true)
    public Optional<String> usernameProblem(String username) {
        Optional<String> problem = UsernamePolicy.problemWith(username);
        if (problem.isPresent()) {
            return problem;
        }
        return users.usernameTaken(username) ? Optional.of("is already taken") : Optional.empty();
    }

    /**
     * Checks the fields of a new account without saving anything, so signup can report every
     * problem at once before sending a code.
     *
     * @param username the requested username
     * @param birthDate the birth date
     * @return the problems found, empty if the fields are acceptable
     */
    @Transactional(readOnly = true)
    public List<FieldViolation> validateNewAccount(String username, LocalDate birthDate) {
        List<FieldViolation> problems = new ArrayList<>();
        usernameProblem(username).ifPresent(p -> problems.add(new FieldViolation("username", p)));
        AgePolicy.problemWith(birthDate, LocalDate.now(clock.withZone(ZoneOffset.UTC)))
                .ifPresent(p -> problems.add(new FieldViolation("birthDate", p)));
        return problems;
    }

    /**
     * Creates an account with a verified email.
     *
     * @param account the new account's details
     * @param emailVerifiedAt when the email was verified
     * @return the created account
     * @throws ApiException {@code VALIDATION_FAILED} if the username or birth date is not
     *     acceptable, or {@code CONFLICT} if the email already has an account
     */
    @Transactional
    public UserAccount create(NewAccount account, Instant emailVerifiedAt) {
        List<FieldViolation> problems = validateNewAccount(account.username(), account.birthDate());
        if (!problems.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "One or more fields are invalid.", problems, null);
        }
        String email = account.email().strip();
        if (users.emailTaken(email)) {
            throw new ApiException(ErrorCode.CONFLICT, "An account with this email already exists.");
        }
        User user = User.create(Ids.newId(clock), email, account.username(), account.birthDate(),
                account.division(), emailVerifiedAt, clock.instant());
        try {
            return toAccount(users.saveAndFlush(user));
        } catch (DataIntegrityViolationException e) {
            // Two signups raced for the same username or email; the unique indexes caught it.
            throw new ApiException(ErrorCode.CONFLICT, "That username or email was just taken. Please try another.", e);
        }
    }

    private static UserAccount toAccount(User user) {
        return new UserAccount(user.id(), user.email(), user.username(), user.isBanned());
    }
}
