package com.liftboard.notifications.repository;

import com.liftboard.common.pagination.KeysetCursor;
import com.liftboard.notifications.domain.ContentKind;
import com.liftboard.notifications.domain.NewNotification;
import com.liftboard.notifications.domain.NotificationType;
import com.liftboard.notifications.domain.PushMessages.PendingItem;
import com.liftboard.notifications.domain.PushPlatform;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Notifications, push settings, push tokens and the push log, in plain SQL (docs/adr/0017).
 *
 * <p>Reading the inbox and the push batch joins {@code users}, {@code blocks}, {@code comments}
 * and {@code gyms}, which belong to other features: a deliberate, read-only exception like the
 * feed's (docs/adr/0013), so a notification from someone who was since blocked, banned or deleted is
 * left out in the same query that pages through the inbox.
 */
@Repository
public class NotificationQueries {

    /** The actor ({@code a}) of a notification ({@code n}) is still someone the recipient may see. */
    private static final String ACTOR_VISIBLE = """
            (n.actor_id IS NULL OR (a.deleted_at IS NULL AND a.banned_at IS NULL
             AND NOT EXISTS (SELECT 1 FROM blocks b
                             WHERE (b.blocker_id = n.recipient_id AND b.blocked_id = n.actor_id)
                                OR (b.blocker_id = n.actor_id AND b.blocked_id = n.recipient_id))))""";

    private final JdbcClient jdbc;

    /**
     * Creates the queries.
     *
     * @param jdbc the database client; it joins the caller's transaction
     */
    public NotificationQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Writes a notification, unless one with the same key exists.
     *
     * @param id the new id
     * @param n the notification
     * @param now the current time
     * @return {@code true} if it was written
     */
    public boolean insert(UUID id, NewNotification n, Instant now) {
        return jdbc.sql("""
                INSERT INTO notifications (id, recipient_id, type, actor_id, post_id, comment_id, gym_id, lift_type,
                                           content_kind, dedup_key, achievement_key, achievement_name, created_at)
                VALUES (:id, :recipient, :type, :actor, :post, :comment, :gym, :lift, :kind, :key, :achievement,
                        :achievementName, :now)
                ON CONFLICT (dedup_key) WHERE dedup_key IS NOT NULL DO NOTHING
                """)
                .param("id", id)
                .param("recipient", n.recipientId())
                .param("type", n.type().name())
                .param("actor", n.actorId())
                .param("post", n.postId())
                .param("comment", n.commentId())
                .param("gym", n.gymId())
                .param("lift", n.liftType())
                .param("kind", n.contentKind() == null ? null : n.contentKind().name())
                .param("key", n.dedupKey())
                .param("achievement", n.achievementKey())
                .param("achievementName", n.achievementName())
                .param("now", utc(now))
                .update() == 1;
    }

    /**
     * Deletes the notification with a key, for an action that was taken back (an unlike, an
     * unfollow, a withdrawn request).
     *
     * @param dedupKey the key
     * @return how many were deleted
     */
    public int retract(String dedupKey) {
        return jdbc.sql("DELETE FROM notifications WHERE dedup_key = :key").param("key", dedupKey).update();
    }

    /**
     * Reads a page of the inbox, newest first, leaving out notifications whose actor was since
     * deleted, banned or blocked.
     *
     * @param recipient the recipient
     * @param after where the previous page ended, or {@code null}
     * @param limit the most rows
     * @return the notifications
     */
    public List<InboxRow> inbox(UUID recipient, KeysetCursor after, int limit) {
        String sql = """
                SELECT n.id, n.type, n.post_id, n.comment_id, n.gym_id, n.lift_type, n.content_kind, n.created_at,
                       n.read_at, n.achievement_key, n.achievement_name, a.username AS actor_username, a.display_name AS actor_display_name,
                       a.avatar_key AS actor_avatar_key, g.name AS gym_name,
                       CASE WHEN c.hidden_at IS NULL THEN c.body END AS comment_body
                FROM notifications n
                LEFT JOIN users a ON a.id = n.actor_id
                LEFT JOIN gyms g ON g.id = n.gym_id
                LEFT JOIN comments c ON c.id = n.comment_id
                WHERE n.recipient_id = :recipient AND\s""" + ACTOR_VISIBLE
                + (after == null ? "" : " AND (n.created_at, n.id) < (:t, :cid)")
                + " ORDER BY n.created_at DESC, n.id DESC LIMIT :limit";
        JdbcClient.StatementSpec statement = jdbc.sql(sql).param("recipient", recipient).param("limit", limit);
        if (after != null) {
            statement = statement.param("t", utc(after.time())).param("cid", after.id());
        }
        return statement.query(NotificationQueries::inboxRow).list();
    }

    /**
     * Counts unread notifications the recipient would see.
     *
     * @param recipient the recipient
     * @return the count
     */
    public long unreadCount(UUID recipient) {
        return jdbc.sql("SELECT count(*) FROM notifications n LEFT JOIN users a ON a.id = n.actor_id"
                        + " WHERE n.recipient_id = :recipient AND n.read_at IS NULL AND " + ACTOR_VISIBLE)
                .param("recipient", recipient)
                .query(Long.class)
                .single();
    }

    /**
     * Marks every notification of the recipient read.
     *
     * @param recipient the recipient
     * @param now the current time
     * @return how many changed
     */
    public int markAllRead(UUID recipient, Instant now) {
        return jdbc.sql("UPDATE notifications SET read_at = :now WHERE recipient_id = :recipient AND read_at IS NULL")
                .param("recipient", recipient)
                .param("now", utc(now))
                .update();
    }

    /**
     * Reads a user's push switches. Types without a row are on.
     *
     * @param userId the user
     * @return every switchable type and whether its pushes are on
     */
    public Map<NotificationType, Boolean> settings(UUID userId) {
        Map<NotificationType, Boolean> settings = new EnumMap<>(NotificationType.class);
        for (NotificationType type : NotificationType.values()) {
            if (type.switchable()) {
                settings.put(type, true);
            }
        }
        jdbc.sql("SELECT type, push_enabled FROM notification_settings WHERE user_id = :user")
                .param("user", userId)
                .query((rs, row) -> Map.entry(NotificationType.valueOf(rs.getString("type")),
                        rs.getBoolean("push_enabled")))
                .list()
                .forEach(e -> settings.put(e.getKey(), e.getValue()));
        return settings;
    }

    /**
     * Saves one push switch.
     *
     * @param userId the user
     * @param type a switchable type
     * @param pushEnabled whether pushes of that type are on
     */
    public void saveSetting(UUID userId, NotificationType type, boolean pushEnabled) {
        jdbc.sql("""
                INSERT INTO notification_settings (user_id, type, push_enabled) VALUES (:user, :type, :on)
                ON CONFLICT (user_id, type) DO UPDATE SET push_enabled = EXCLUDED.push_enabled
                """)
                .param("user", userId)
                .param("type", type.name())
                .param("on", pushEnabled)
                .update();
    }

    /**
     * Registers a device's push token for a user. A token registered by someone else before (a
     * shared or resold phone) moves to this user.
     *
     * @param token the Expo push token
     * @param userId the user
     * @param platform the phone platform
     * @param now the current time
     */
    public void upsertToken(String token, UUID userId, PushPlatform platform, Instant now) {
        jdbc.sql("""
                INSERT INTO push_tokens (token, user_id, platform, created_at, last_seen_at)
                VALUES (:token, :user, :platform, :now, :now)
                ON CONFLICT (token) DO UPDATE
                    SET user_id = EXCLUDED.user_id, platform = EXCLUDED.platform, last_seen_at = EXCLUDED.last_seen_at
                """)
                .param("token", token)
                .param("user", userId)
                .param("platform", platform.name())
                .param("now", utc(now))
                .update();
    }

    /**
     * Keeps only a user's most recently seen tokens.
     *
     * @param userId the user
     * @param keep how many to keep
     * @return how many were deleted
     */
    public int trimTokens(UUID userId, int keep) {
        return jdbc.sql("""
                DELETE FROM push_tokens WHERE user_id = :user AND token NOT IN (
                    SELECT token FROM push_tokens WHERE user_id = :user ORDER BY last_seen_at DESC, token LIMIT :keep)
                """)
                .param("user", userId)
                .param("keep", keep)
                .update();
    }

    /**
     * Removes one of a user's tokens (signing out on that device).
     *
     * @param token the token
     * @param userId the user; someone else's token is left alone
     * @return how many were deleted
     */
    public int deleteToken(String token, UUID userId) {
        return jdbc.sql("DELETE FROM push_tokens WHERE token = :token AND user_id = :user")
                .param("token", token)
                .param("user", userId)
                .update();
    }

    /**
     * Removes a token the push service says no longer exists.
     *
     * @param token the token
     * @return how many were deleted
     */
    public int deleteTokenEverywhere(String token) {
        return jdbc.sql("DELETE FROM push_tokens WHERE token = :token").param("token", token).update();
    }

    /**
     * Lists a user's push tokens.
     *
     * @param userId the user
     * @return the tokens, most recently seen first
     */
    public List<String> tokens(UUID userId) {
        return jdbc.sql("SELECT token FROM push_tokens WHERE user_id = :user ORDER BY last_seen_at DESC, token")
                .param("user", userId)
                .query(String.class)
                .list();
    }

    /**
     * Lists recipients with notifications waiting for the push job.
     *
     * @param dueBefore only notifications made before this time count, so quick follow-ups group
     * @param limit the most recipients
     * @return their ids
     */
    public List<UUID> recipientsWithPendingPushes(Instant dueBefore, int limit) {
        return jdbc.sql("""
                SELECT recipient_id FROM notifications
                WHERE push_status = 'PENDING' AND created_at <= :due
                GROUP BY recipient_id ORDER BY min(created_at) LIMIT :limit
                """)
                .param("due", utc(dueBefore))
                .param("limit", limit)
                .query(UUID.class)
                .list();
    }

    /**
     * Locks and reads a recipient's waiting notifications, newest first, with what the push job
     * needs to decide. Rows another process holds are skipped.
     *
     * @param recipient the recipient
     * @return the waiting notifications
     */
    public List<PendingRow> lockPending(UUID recipient) {
        return jdbc.sql("""
                SELECT n.id, n.type, n.post_id, n.lift_type, n.content_kind, n.achievement_name,
                       coalesce(a.display_name, a.username) AS actor_name, g.name AS gym_name,
                       CASE WHEN c.hidden_at IS NULL THEN c.body END AS comment_body,
                       coalesce(s.push_enabled, TRUE) AS push_enabled,
                """ + ACTOR_VISIBLE + """
                 AS actor_ok
                FROM notifications n
                LEFT JOIN users a ON a.id = n.actor_id
                LEFT JOIN gyms g ON g.id = n.gym_id
                LEFT JOIN comments c ON c.id = n.comment_id
                LEFT JOIN notification_settings s ON s.user_id = n.recipient_id AND s.type = n.type
                WHERE n.recipient_id = :recipient AND n.push_status = 'PENDING'
                ORDER BY n.created_at DESC, n.id DESC
                FOR UPDATE OF n SKIP LOCKED
                """)
                .param("recipient", recipient)
                .query((rs, row) -> new PendingRow(new PendingItem(rs.getObject("id", UUID.class),
                        NotificationType.valueOf(rs.getString("type")), rs.getString("actor_name"),
                        rs.getObject("post_id", UUID.class), rs.getString("comment_body"), rs.getString("gym_name"),
                        rs.getString("lift_type"), kind(rs.getString("content_kind")), rs.getString("achievement_name")),
                        rs.getBoolean("push_enabled"), rs.getBoolean("actor_ok")))
                .list();
    }

    /**
     * Sets the push status of notifications.
     *
     * @param ids the notifications
     * @param status {@code SENT} or {@code SKIPPED}
     * @return how many changed
     */
    public int markPush(List<UUID> ids, String status) {
        if (ids.isEmpty()) {
            return 0;
        }
        return jdbc.sql("UPDATE notifications SET push_status = :status WHERE id IN (:ids)")
                .param("status", status)
                .param("ids", ids)
                .update();
    }

    /**
     * Returns whether a user can be pushed to at all: the account exists, is not deleted and not banned.
     *
     * @param userId the user
     * @return {@code true} if so
     */
    public boolean recipientActive(UUID userId) {
        return jdbc.sql("SELECT count(*) > 0 FROM users WHERE id = :id AND deleted_at IS NULL AND banned_at IS NULL")
                .param("id", userId)
                .query(Boolean.class)
                .single();
    }

    /**
     * Counts pushes sent to a user since a time.
     *
     * @param userId the user
     * @param since the start
     * @return the count
     */
    public int pushesSince(UUID userId, Instant since) {
        return jdbc.sql("SELECT count(*) FROM push_sends WHERE user_id = :user AND sent_at > :since")
                .param("user", userId)
                .param("since", utc(since))
                .query(Integer.class)
                .single();
    }

    /**
     * Returns when the last push to a user was sent.
     *
     * @param userId the user
     * @return the time, or empty if never (in the kept window)
     */
    public Optional<Instant> lastPush(UUID userId) {
        return jdbc.sql("SELECT max(sent_at) FROM push_sends WHERE user_id = :user")
                .param("user", userId)
                .query((rs, row) -> {
                    OffsetDateTime at = rs.getObject(1, OffsetDateTime.class);
                    return at == null ? null : at.toInstant();
                })
                .optional();
    }

    /**
     * Records a push, for the daily cap.
     *
     * @param id the new id
     * @param userId the user
     * @param now the current time
     * @param notifications how many notifications it stood for
     */
    public void recordPush(UUID id, UUID userId, Instant now, int notifications) {
        jdbc.sql("INSERT INTO push_sends (id, user_id, sent_at, notifications) VALUES (:id, :user, :now, :count)")
                .param("id", id)
                .param("user", userId)
                .param("now", utc(now))
                .param("count", notifications)
                .update();
    }

    /**
     * Deletes old notifications and old push records.
     *
     * @param notificationsBefore notifications made before this go
     * @param pushesBefore push records before this go
     * @return how many rows were deleted
     */
    public int deleteOld(Instant notificationsBefore, Instant pushesBefore) {
        int notifications = jdbc.sql("DELETE FROM notifications WHERE created_at < :cutoff")
                .param("cutoff", utc(notificationsBefore)).update();
        int pushes = jdbc.sql("DELETE FROM push_sends WHERE sent_at < :cutoff")
                .param("cutoff", utc(pushesBefore)).update();
        return notifications + pushes;
    }

    /**
     * Deletes everything about a deleted account: its tokens, switches, push log and notifications
     * it received or caused.
     *
     * @param userId the account
     */
    public void deleteAllFor(UUID userId) {
        jdbc.sql("DELETE FROM push_tokens WHERE user_id = :user").param("user", userId).update();
        jdbc.sql("DELETE FROM notification_settings WHERE user_id = :user").param("user", userId).update();
        jdbc.sql("DELETE FROM push_sends WHERE user_id = :user").param("user", userId).update();
        jdbc.sql("DELETE FROM notifications WHERE recipient_id = :user OR actor_id = :user")
                .param("user", userId).update();
    }

    /**
     * Lists what is stored about a user's notifications, for the data export. Tokens are listed by
     * platform and date only.
     *
     * @param userId the user
     * @return the export rows
     */
    public ExportRows exportFor(UUID userId) {
        List<ExportRows.ExportedNotification> notifications = jdbc.sql("""
                SELECT type, created_at, read_at FROM notifications WHERE recipient_id = :user
                ORDER BY created_at DESC
                """)
                .param("user", userId)
                .query((rs, row) -> new ExportRows.ExportedNotification(rs.getString("type"),
                        instant(rs, "created_at"), nullableInstant(rs, "read_at")))
                .list();
        List<ExportRows.ExportedDevice> devices = jdbc.sql(
                        "SELECT platform, created_at, last_seen_at FROM push_tokens WHERE user_id = :user ORDER BY created_at")
                .param("user", userId)
                .query((rs, row) -> new ExportRows.ExportedDevice(rs.getString("platform"), instant(rs, "created_at"),
                        instant(rs, "last_seen_at")))
                .list();
        return new ExportRows(notifications, devices, settings(userId));
    }

    /**
     * What the data export lists.
     *
     * @param notifications notifications received
     * @param pushDevices devices registered for pushes
     * @param pushSettings the push switches
     */
    public record ExportRows(List<ExportedNotification> notifications, List<ExportedDevice> pushDevices,
            Map<NotificationType, Boolean> pushSettings) {

        /**
         * One notification.
         *
         * @param type what it was about
         * @param createdAt when
         * @param readAt when it was read, or {@code null}
         */
        public record ExportedNotification(String type, Instant createdAt, Instant readAt) {
        }

        /**
         * One device.
         *
         * @param platform Android or iOS
         * @param registeredAt when it was registered
         * @param lastSeenAt when it last registered again
         */
        public record ExportedDevice(String platform, Instant registeredAt, Instant lastSeenAt) {
        }
    }

    /**
     * One inbox row.
     *
     * @param id the notification
     * @param type what it is about
     * @param actorUsername the actor's username, or {@code null}
     * @param actorDisplayName the actor's display name, or {@code null}
     * @param actorAvatarKey the actor's avatar storage key, or {@code null}
     * @param postId the post, or {@code null}
     * @param commentId the comment, or {@code null}
     * @param commentBody the comment's text, or {@code null}
     * @param gymId the gym, or {@code null}
     * @param gymName the gym's name, or {@code null}
     * @param liftType the lift, or {@code null}
     * @param contentKind what was removed, or {@code null}
     * @param createdAt when it happened
     * @param readAt when it was read, or {@code null}
     * @param achievementKey the achievement, or {@code null}
     * @param achievementName the badge's name, or {@code null}
     */
    public record InboxRow(UUID id, NotificationType type, String actorUsername, String actorDisplayName,
            String actorAvatarKey, UUID postId, UUID commentId, String commentBody, UUID gymId, String gymName,
            String liftType, ContentKind contentKind, Instant createdAt, Instant readAt, String achievementKey,
            String achievementName) {
    }

    /**
     * One waiting notification, as the push job sees it.
     *
     * @param item the names a push shows
     * @param pushEnabled whether the recipient wants pushes of this type
     * @param actorVisible whether the actor is still someone the recipient may see
     */
    public record PendingRow(PendingItem item, boolean pushEnabled, boolean actorVisible) {
    }

    private static InboxRow inboxRow(ResultSet rs, int row) throws SQLException {
        return new InboxRow(rs.getObject("id", UUID.class), NotificationType.valueOf(rs.getString("type")),
                rs.getString("actor_username"), rs.getString("actor_display_name"), rs.getString("actor_avatar_key"),
                rs.getObject("post_id", UUID.class), rs.getObject("comment_id", UUID.class),
                rs.getString("comment_body"), rs.getObject("gym_id", UUID.class), rs.getString("gym_name"),
                rs.getString("lift_type"), kind(rs.getString("content_kind")), instant(rs, "created_at"),
                nullableInstant(rs, "read_at"), rs.getString("achievement_key"), rs.getString("achievement_name"));
    }

    private static ContentKind kind(String value) {
        return value == null ? null : ContentKind.valueOf(value);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, OffsetDateTime.class).toInstant();
    }

    private static Instant nullableInstant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
