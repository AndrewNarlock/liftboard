package com.liftboard.notifications.service;

import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.error.FieldViolation;
import com.liftboard.common.pagination.KeysetCursor;
import com.liftboard.media.service.MediaUrls;
import com.liftboard.notifications.domain.ContentKind;
import com.liftboard.notifications.domain.NotificationType;
import com.liftboard.notifications.domain.PushPlatform;
import com.liftboard.notifications.repository.NotificationQueries;
import com.liftboard.notifications.repository.NotificationQueries.InboxRow;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The caller's notifications, push switches and push devices (docs/PLAN.md sections 5.3 and 14.7,
 * docs/adr/0017). Everything acts on the caller only.
 */
@Service
public class NotificationService {

    /** The longest page the app may ask for. */
    public static final int MAX_PAGE_SIZE = 50;
    /** What an Expo push token looks like. */
    static final Pattern EXPO_TOKEN = Pattern.compile("^Expo(nent)?PushToken\\[[A-Za-z0-9_-]{10,180}]$");
    private static final String CURSOR_KIND = "nt";

    private final NotificationQueries queries;
    private final MediaUrls mediaUrls;
    private final NotificationProperties properties;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param queries notification records
     * @param mediaUrls signs avatar URLs
     * @param properties page size and device limit
     * @param clock the application clock
     */
    public NotificationService(NotificationQueries queries, MediaUrls mediaUrls, NotificationProperties properties,
            Clock clock) {
        this.queries = queries;
        this.mediaUrls = mediaUrls;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Lists the caller's notifications, newest first.
     *
     * @param userId the caller
     * @param cursor where the previous page ended, or {@code null}
     * @param limit notifications per page, or {@code null} for the default
     * @return one page and the unread count
     * @throws ApiException {@code VALIDATION_FAILED} for a bad cursor or limit
     */
    @Transactional(readOnly = true)
    public InboxPage inbox(UUID userId, String cursor, Integer limit) {
        int rows = limit == null ? properties.pageSize() : limit;
        if (rows < 1 || rows > MAX_PAGE_SIZE) {
            throw invalid("limit", "must be between 1 and " + MAX_PAGE_SIZE);
        }
        KeysetCursor after;
        try {
            after = KeysetCursor.decodeOptional(CURSOR_KIND, cursor);
        } catch (IllegalArgumentException e) {
            throw invalid("cursor", "is not valid");
        }
        List<InboxRow> found = queries.inbox(userId, after, rows + 1);
        boolean more = found.size() > rows;
        List<InboxRow> page = more ? found.subList(0, rows) : found;
        String next = more ? new KeysetCursor(CURSOR_KIND, page.getLast().createdAt(), page.getLast().id()).encode()
                : null;
        return new InboxPage(page.stream().map(this::item).toList(), next, queries.unreadCount(userId));
    }

    /**
     * Counts the caller's unread notifications, for the badge.
     *
     * @param userId the caller
     * @return the count
     */
    @Transactional(readOnly = true)
    public long unreadCount(UUID userId) {
        return queries.unreadCount(userId);
    }

    /**
     * Marks all the caller's notifications read.
     *
     * @param userId the caller
     */
    @Transactional
    public void markAllRead(UUID userId) {
        queries.markAllRead(userId, clock.instant());
    }

    /**
     * Reads the caller's push switches.
     *
     * @param userId the caller
     * @return every switchable type and whether its pushes are on
     */
    @Transactional(readOnly = true)
    public Map<NotificationType, Boolean> settings(UUID userId) {
        return queries.settings(userId);
    }

    /**
     * Changes some of the caller's push switches.
     *
     * @param userId the caller
     * @param changes types and whether their pushes should be on
     * @return all switches afterwards
     * @throws ApiException {@code VALIDATION_FAILED} for a type that cannot be switched off
     */
    @Transactional
    public Map<NotificationType, Boolean> changeSettings(UUID userId, Map<NotificationType, Boolean> changes) {
        for (Map.Entry<NotificationType, Boolean> change : changes.entrySet()) {
            if (!change.getKey().switchable()) {
                throw invalid("settings", change.getKey() + " notices are always on");
            }
            if (change.getValue() == null) {
                throw invalid("settings", "push must be true or false");
            }
        }
        changes.forEach((type, on) -> queries.saveSetting(userId, type, on));
        return queries.settings(userId);
    }

    /**
     * Registers the caller's device for pushes. Only the most recently seen devices are kept.
     *
     * @param userId the caller
     * @param token the device's Expo push token
     * @param platform Android or iOS
     * @throws ApiException {@code VALIDATION_FAILED} if the token is not an Expo push token
     */
    @Transactional
    public void registerDevice(UUID userId, String token, PushPlatform platform) {
        if (token == null || !EXPO_TOKEN.matcher(token).matches()) {
            throw invalid("token", "must be an Expo push token");
        }
        queries.upsertToken(token, userId, platform, clock.instant());
        queries.trimTokens(userId, properties.maxTokensPerUser());
    }

    /**
     * Stops pushes to one of the caller's devices (signing out). Unknown tokens are ignored.
     *
     * @param userId the caller
     * @param token the device's Expo push token
     */
    @Transactional
    public void unregisterDevice(UUID userId, String token) {
        if (token != null) {
            queries.deleteToken(token, userId);
        }
    }

    private NotificationItem item(InboxRow row) {
        Actor actor = row.actorUsername() == null ? null
                : new Actor(row.actorUsername(), row.actorDisplayName(), mediaUrls.signedUrl(row.actorAvatarKey()));
        return new NotificationItem(row.id(), row.type(), actor, row.postId(), row.commentId(), row.commentBody(),
                row.gymId(), row.gymName(), row.liftType(), row.contentKind(), row.createdAt(), row.readAt() != null,
                row.achievementKey(), row.achievementName());
    }

    private static ApiException invalid(String field, String message) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, "The request was not accepted.",
                List.of(new FieldViolation(field, message)), null);
    }

    /**
     * One page of the inbox.
     *
     * @param items the notifications, newest first
     * @param nextCursor the cursor for the next page, or {@code null} on the last page
     * @param unreadCount unread notifications in total
     */
    public record InboxPage(List<NotificationItem> items, String nextCursor, long unreadCount) {
    }

    /**
     * One notification as the app shows it. The app writes the sentence from the type.
     *
     * @param id the notification
     * @param type what it is about
     * @param actor who did it, or {@code null} for moderation notices
     * @param postId the post, or {@code null}
     * @param commentId the comment, or {@code null}
     * @param commentPreview the comment's text, or {@code null}
     * @param gymId the gym, or {@code null}
     * @param gymName the gym's name, or {@code null}
     * @param liftType the lift, or {@code null}
     * @param contentKind what was removed, or {@code null}
     * @param createdAt when it happened
     * @param read whether the caller has seen it
     * @param achievementKey the achievement, or {@code null}
     * @param achievementName the badge's name, or {@code null}
     */
    public record NotificationItem(UUID id, NotificationType type, Actor actor, UUID postId, UUID commentId,
            String commentPreview, UUID gymId, String gymName, String liftType, ContentKind contentKind,
            Instant createdAt, boolean read, String achievementKey, String achievementName) {
    }

    /**
     * Who did it.
     *
     * @param username their username
     * @param displayName their display name, or {@code null}
     * @param avatarUrl a short-lived avatar URL, or {@code null}
     */
    public record Actor(String username, String displayName, String avatarUrl) {
    }
}
