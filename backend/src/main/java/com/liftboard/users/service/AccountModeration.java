package com.liftboard.users.service;

import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.media.service.MediaUrls;
import com.liftboard.media.service.UploadService;
import com.liftboard.users.domain.User;
import com.liftboard.users.domain.UserBannedEvent;
import com.liftboard.users.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What moderators can do to an account (docs/PLAN.md section 5.6, docs/adr/0015): ban, unban and
 * clear an offensive profile, plus the lookups the admin page needs. The moderation feature calls
 * these and writes the audit log; nothing here checks roles, which the admin API does.
 *
 * <p>A ban is reversible: it hides the account everywhere (every read filters on
 * {@code banned_at}) and publishes {@link UserBannedEvent}, on which the auth feature revokes every
 * session. Unbanning brings everything back; the person signs in again.
 */
@Service
public class AccountModeration {

    private static final int MAX_SEARCH_RESULTS = 20;

    private final UserRepository users;
    private final UploadService uploads;
    private final MediaUrls mediaUrls;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param users user records
     * @param uploads deletes a cleared avatar's file
     * @param mediaUrls signs avatar URLs for the admin page
     * @param events tells the auth feature about a ban
     * @param clock the application clock
     */
    public AccountModeration(UserRepository users, UploadService uploads, MediaUrls mediaUrls,
            ApplicationEventPublisher events, Clock clock) {
        this.users = users;
        this.uploads = uploads;
        this.mediaUrls = mediaUrls;
        this.events = events;
        this.clock = clock;
    }

    /**
     * Bans an account and ends its sessions.
     *
     * @param userId the account
     * @param reason the moderator's note, at most {@link User#MAX_BAN_REASON} characters, or {@code null}
     * @return the account's email and username, for the notice email; empty if it was already banned
     * @throws ApiException {@code NOT_FOUND} if there is no live account with that id
     */
    @Transactional
    public Optional<UserAccount> ban(UUID userId, String reason) {
        User user = live(userId);
        Instant now = clock.instant();
        if (!user.ban(reason, now)) {
            return Optional.empty();
        }
        users.saveAndFlush(user);
        events.publishEvent(new UserBannedEvent(userId, now));
        return Optional.of(new UserAccount(user.id(), user.email(), user.username(), true));
    }

    /**
     * Lifts a ban.
     *
     * @param userId the account
     * @return {@code true} if it was banned
     * @throws ApiException {@code NOT_FOUND} if there is no live account with that id
     */
    @Transactional
    public boolean unban(UUID userId) {
        User user = live(userId);
        if (!user.unban(clock.instant())) {
            return false;
        }
        users.saveAndFlush(user);
        return true;
    }

    /**
     * Clears an account's display name, bio and avatar. The avatar file is deleted after commit.
     *
     * @param userId the account
     * @throws ApiException {@code NOT_FOUND} if there is no live account with that id
     */
    @Transactional
    public void clearProfile(UUID userId) {
        User user = live(userId);
        String avatarKey = user.avatarKey();
        user.clearProfileText(clock.instant());
        users.saveAndFlush(user);
        uploads.deleteMediaAfterCommit(avatarKey);
    }

    /**
     * Reads an account for the admin page, banned or not.
     *
     * @param userId the account
     * @return the account, or empty if there is no live account with that id
     */
    @Transactional(readOnly = true)
    public Optional<ModeratedAccount> find(UUID userId) {
        return users.findById(userId).filter(u -> !u.isDeleted()).map(this::view);
    }

    /**
     * Finds accounts whose username starts with some text, banned or not, for the admin page.
     *
     * @param prefix the start of a username, at least 1 character
     * @return at most 20 accounts, in username order
     */
    @Transactional(readOnly = true)
    public List<ModeratedAccount> search(String prefix) {
        String cleaned = prefix == null ? "" : prefix.strip().toLowerCase(Locale.ROOT);
        if (cleaned.isEmpty() || cleaned.length() > 20) {
            return List.of();
        }
        // "_" and "%" are LIKE wildcards and usernames contain underscores, so escape them.
        String escaped = cleaned.replace("!", "!!").replace("%", "!%").replace("_", "!_");
        return users.searchByUsernamePrefix(escaped, PageRequest.of(0, MAX_SEARCH_RESULTS)).stream()
                .map(this::view).toList();
    }

    private User live(UUID userId) {
        return users.findById(userId).filter(u -> !u.isDeleted())
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "No such user."));
    }

    private ModeratedAccount view(User user) {
        return new ModeratedAccount(user.id(), user.username(), user.displayName(), user.bio(),
                mediaUrls.signedUrl(user.avatarKey()), user.profileVisibility().name(), user.createdAt(),
                user.bannedAt(), user.banReason());
    }

    /**
     * An account as the admin page shows it. No email, birth date, height or weight: a moderator
     * does not need them to judge content.
     *
     * @param id the user id
     * @param username the username
     * @param displayName the display name, or {@code null}
     * @param bio the bio, or {@code null}
     * @param avatarUrl a short-lived avatar URL, or {@code null}
     * @param profileVisibility {@code PUBLIC} or {@code FOLLOWERS}
     * @param createdAt when the account was made
     * @param bannedAt when it was banned, or {@code null}
     * @param banReason the moderator's note on the ban, or {@code null}
     */
    public record ModeratedAccount(UUID id, String username, String displayName, String bio, String avatarUrl,
            String profileVisibility, Instant createdAt, Instant bannedAt, String banReason) {
    }
}
