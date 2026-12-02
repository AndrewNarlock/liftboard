package com.liftboard.auth.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.liftboard.auth.domain.StaffRole;
import com.liftboard.auth.repository.StaffQueries;
import com.liftboard.common.account.AccountDeletedEvent;
import com.liftboard.users.domain.UserBannedEvent;
import com.liftboard.users.service.UserAccounts;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Decides, for every request, whether the account behind a valid access token may still use the
 * API (docs/adr/0016). Access tokens are stateless and last 15 minutes, so without this a banned or
 * deleted account could keep going until its token expired.
 *
 * <p>An app token is let through while the account exists and is neither deleted nor banned. A
 * staff token (admin page) also needs the account to still hold the role in the token, or a higher
 * one. Answers are cached briefly per account, so a busy user costs one lookup every
 * {@code liftboard.auth.access-check-ttl}. A ban or deletion in this process clears the account's
 * entry at once, both when it happens and after it commits; another API process would notice within
 * the cache time.
 */
@Component
public class AccessGate {

    private final UserAccounts accounts;
    private final StaffQueries staff;
    private final Cache<UUID, Access> cache;

    /**
     * Creates the gate.
     *
     * @param accounts tells whether an account is active
     * @param staff tells an account's staff role
     * @param properties how long answers are cached
     */
    public AccessGate(UserAccounts accounts, StaffQueries staff, AuthProperties properties) {
        this.accounts = accounts;
        this.staff = staff;
        this.cache = Caffeine.newBuilder()
                .maximumSize(100_000)
                .expireAfterWrite(properties.accessCheckTtl())
                .build();
    }

    /**
     * Checks an access token's account.
     *
     * @param userId the token's subject
     * @param staffRole the role a staff token claims, or {@code null} for an app token
     * @return {@code true} if the request may go ahead
     */
    public boolean permits(UUID userId, StaffRole staffRole) {
        Access access = cache.get(userId, this::load);
        if (!access.active()) {
            return false;
        }
        return staffRole == null || (access.role() != null && access.role().includes(staffRole));
    }

    /**
     * Forgets what is known about an account, so its next request is checked afresh.
     *
     * @param userId the account
     */
    public void forget(UUID userId) {
        cache.invalidate(userId);
    }

    /**
     * Shuts out a banned account at once.
     *
     * @param event the ban
     */
    @EventListener
    public void onBanned(UserBannedEvent event) {
        forget(event.userId());
    }

    /**
     * Forgets a banned account again once the ban commits, in case a request cached it as active in
     * between.
     *
     * @param event the ban
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void afterBanned(UserBannedEvent event) {
        forget(event.userId());
    }

    /**
     * Shuts out a deleted account at once.
     *
     * @param event the deletion
     */
    @EventListener
    public void onDeleted(AccountDeletedEvent event) {
        forget(event.userId());
    }

    /**
     * Forgets a deleted account again once the deletion commits.
     *
     * @param event the deletion
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void afterDeleted(AccountDeletedEvent event) {
        forget(event.userId());
    }

    private Access load(UUID userId) {
        boolean active = accounts.isActive(userId);
        return new Access(active, active ? staff.role(userId).orElse(null) : null);
    }

    /** What is known about one account. */
    private record Access(boolean active, StaffRole role) {
    }
}
