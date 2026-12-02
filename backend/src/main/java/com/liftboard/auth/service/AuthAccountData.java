package com.liftboard.auth.service;

import com.liftboard.auth.domain.AuthProvider;
import com.liftboard.auth.domain.RevokeReason;
import com.liftboard.auth.repository.AuthIdentityRepository;
import com.liftboard.auth.repository.OneTimeCodeRepository;
import com.liftboard.common.account.AccountDeletedEvent;
import com.liftboard.users.domain.UserBannedEvent;
import com.liftboard.common.account.PersonalDataContributor;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * The auth feature's part in account deletion and data export.
 *
 * <p>On deletion (inside the deleting transaction) it removes every sign-in method, so an Apple or
 * Google account can sign up afresh, deletes outstanding codes, and revokes every session. For the
 * export it lists sign-in methods and active sessions, never secrets.
 */
@Component
public class AuthAccountData implements PersonalDataContributor {

    private final AuthIdentityRepository identities;
    private final OneTimeCodeRepository oneTimeCodes;
    private final SessionService sessions;

    /**
     * Creates the component.
     *
     * @param identities sign-in methods
     * @param oneTimeCodes outstanding codes
     * @param sessions sessions
     */
    public AuthAccountData(AuthIdentityRepository identities, OneTimeCodeRepository oneTimeCodes,
            SessionService sessions) {
        this.identities = identities;
        this.oneTimeCodes = oneTimeCodes;
        this.sessions = sessions;
    }

    /**
     * Removes the deleted account's sign-in data.
     *
     * @param event the deletion
     */
    @EventListener
    public void onAccountDeleted(AccountDeletedEvent event) {
        identities.deleteAllForUser(event.userId());
        oneTimeCodes.deleteAllForUser(event.userId());
        sessions.revokeAll(event.userId(), RevokeReason.ACCOUNT_DELETED);
    }

    /**
     * Ends every session of a banned account, in the banning transaction (docs/adr/0016). Its access
     * tokens stop working at once too, through {@link AccessGate}.
     *
     * @param event the ban
     */
    @EventListener
    public void onBanned(UserBannedEvent event) {
        sessions.revokeAll(event.userId(), RevokeReason.BANNED);
    }

    @Override
    public String sectionName() {
        return "signIn";
    }

    @Override
    public Object exportFor(UUID userId) {
        List<SignInMethod> methods = identities.findAllByUserIdOrderByCreatedAt(userId).stream()
                .map(i -> new SignInMethod(i.provider(), i.createdAt(), i.lastUsedAt()))
                .toList();
        List<ActiveSession> active = sessions.activeSessions(userId).stream()
                .map(t -> new ActiveSession(t.deviceInfo(), t.createdAt(), t.expiresAt()))
                .toList();
        return new SignInData(methods, active);
    }

    /**
     * The export section.
     *
     * @param methods how the user can sign in
     * @param activeSessions devices that are signed in
     */
    public record SignInData(List<SignInMethod> methods, List<ActiveSession> activeSessions) {
    }

    /**
     * One sign-in method.
     *
     * @param provider password, Apple or Google
     * @param addedAt when it was added
     * @param lastUsedAt when it was last used
     */
    public record SignInMethod(AuthProvider provider, Instant addedAt, Instant lastUsedAt) {
    }

    /**
     * One signed-in device.
     *
     * @param device the device description
     * @param refreshedAt when the session last refreshed
     * @param expiresAt when it expires unless used
     */
    public record ActiveSession(String device, Instant refreshedAt, Instant expiresAt) {
    }
}
