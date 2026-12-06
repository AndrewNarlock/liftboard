package com.liftboard.notifications.domain;

import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * A notification to write. Build one with the factory methods, which fill the fields each type
 * needs and the key that keeps the same event from being written twice.
 *
 * @param recipientId who gets it
 * @param type what it is about
 * @param actorId who did it, or {@code null} (moderation notices)
 * @param postId the post it is about, or {@code null}
 * @param commentId the comment it is about, or {@code null}
 * @param gymId the gym it is about, or {@code null}
 * @param liftType the lift it is about ({@code SQUAT}, {@code BENCH} or {@code DEADLIFT}), or
 *     {@code null}
 * @param contentKind what was removed, for {@link NotificationType#CONTENT_REMOVED}, or {@code null}
 * @param dedupKey a key that is the same for the same event, or {@code null} if every write is new
 * @param achievementKey the achievement, for {@link NotificationType#ACHIEVEMENT}, or {@code null}
 * @param achievementName the badge's name at the time, for {@link NotificationType#ACHIEVEMENT}, or
 *     {@code null}; stored so this feature does not need the achievement list (docs/adr/0021)
 */
public record NewNotification(UUID recipientId, NotificationType type, UUID actorId, UUID postId, UUID commentId,
        UUID gymId, String liftType, ContentKind contentKind, String dedupKey, String achievementKey,
        String achievementName) {

    /** Checks the required values and that nobody notifies themselves. */
    public NewNotification {
        Objects.requireNonNull(recipientId, "recipientId");
        Objects.requireNonNull(type, "type");
        if (recipientId.equals(actorId)) {
            throw new IllegalArgumentException("a notification cannot be about the recipient's own action");
        }
        if ((type == NotificationType.ACHIEVEMENT) != (achievementKey != null && achievementName != null)) {
            throw new IllegalArgumentException("an achievement notification needs the achievement, and only it");
        }
    }

    /**
     * Creates a notification that is not about an achievement.
     *
     * @param recipientId who gets it
     * @param type what it is about
     * @param actorId who did it, or {@code null}
     * @param postId the post, or {@code null}
     * @param commentId the comment, or {@code null}
     * @param gymId the gym, or {@code null}
     * @param liftType the lift, or {@code null}
     * @param contentKind what was removed, or {@code null}
     * @param dedupKey the key that keeps the same event from being written twice, or {@code null}
     */
    public NewNotification(UUID recipientId, NotificationType type, UUID actorId, UUID postId, UUID commentId,
            UUID gymId, String liftType, ContentKind contentKind, String dedupKey) {
        this(recipientId, type, actorId, postId, commentId, gymId, liftType, contentKind, dedupKey, null, null);
    }

    /**
     * Someone earned an achievement. Written once per person and achievement.
     *
     * @param recipientId who earned it
     * @param achievementKey the achievement's key, such as {@code first_rep}
     * @param achievementName the badge's name, such as "First Rep"
     * @return the notification
     */
    public static NewNotification achievement(UUID recipientId, String achievementKey, String achievementName) {
        Objects.requireNonNull(achievementKey, "achievementKey");
        Objects.requireNonNull(achievementName, "achievementName");
        return new NewNotification(recipientId, NotificationType.ACHIEVEMENT, null, null, null, null, null, null,
                "achievement:" + recipientId + ":" + achievementKey, achievementKey, achievementName);
    }

    /**
     * Someone liked a post.
     *
     * @param actorId who liked it
     * @param authorId the post's author
     * @param postId the post
     * @return the notification
     */
    public static NewNotification like(UUID actorId, UUID authorId, UUID postId) {
        return new NewNotification(authorId, NotificationType.LIKE, actorId, postId, null, null, null, null,
                likeKey(actorId, postId));
    }

    /**
     * Someone commented on a post.
     *
     * @param actorId who commented
     * @param authorId the post's author
     * @param postId the post
     * @param commentId the comment
     * @return the notification
     */
    public static NewNotification comment(UUID actorId, UUID authorId, UUID postId, UUID commentId) {
        return new NewNotification(authorId, NotificationType.COMMENT, actorId, postId, commentId, null, null, null,
                "comment:" + commentId);
    }

    /**
     * Someone followed a public profile.
     *
     * @param followerId who followed
     * @param followeeId whom
     * @return the notification
     */
    public static NewNotification newFollower(UUID followerId, UUID followeeId) {
        return new NewNotification(followeeId, NotificationType.NEW_FOLLOWER, followerId, null, null, null, null, null,
                followKey(NotificationType.NEW_FOLLOWER, followerId, followeeId));
    }

    /**
     * Someone asked to follow a followers-only profile.
     *
     * @param followerId who asked
     * @param ownerId whom
     * @return the notification
     */
    public static NewNotification followRequest(UUID followerId, UUID ownerId) {
        return new NewNotification(ownerId, NotificationType.FOLLOW_REQUEST, followerId, null, null, null, null, null,
                followKey(NotificationType.FOLLOW_REQUEST, followerId, ownerId));
    }

    /**
     * A profile's owner accepted a request.
     *
     * @param ownerId who accepted
     * @param followerId who had asked
     * @return the notification
     */
    public static NewNotification followAccepted(UUID ownerId, UUID followerId) {
        return new NewNotification(followerId, NotificationType.FOLLOW_ACCEPTED, ownerId, null, null, null, null, null,
                followKey(NotificationType.FOLLOW_ACCEPTED, ownerId, followerId));
    }

    /**
     * Someone passed the recipient on a gym's board.
     *
     * @param actorId who passed them
     * @param recipientId who was passed
     * @param gymId the gym
     * @param liftType the lift
     * @param bestLiftId the actor's lift that did it; the same lift never notifies the same person twice
     * @return the notification
     */
    public static NewNotification passedOnBoard(UUID actorId, UUID recipientId, UUID gymId, String liftType,
            UUID bestLiftId) {
        return new NewNotification(recipientId, NotificationType.PASSED_ON_BOARD, actorId, null, null, gymId, liftType,
                null, "passed:" + recipientId + ":" + bestLiftId);
    }

    /**
     * A moderator removed something. Every removal is its own notice.
     *
     * @param recipientId whose it was
     * @param kind what it was
     * @return the notification
     */
    public static NewNotification contentRemoved(UUID recipientId, ContentKind kind) {
        Objects.requireNonNull(kind, "kind");
        return new NewNotification(recipientId, NotificationType.CONTENT_REMOVED, null, null, null, null, null, kind,
                null);
    }

    /**
     * The key of a like notification, for taking it back on unlike.
     *
     * @param actorId who liked
     * @param postId the post
     * @return the key
     */
    public static String likeKey(UUID actorId, UUID postId) {
        return "like:" + actorId + ":" + postId;
    }

    /**
     * The key of a follow-related notification, for taking it back.
     *
     * @param type {@link NotificationType#NEW_FOLLOWER}, {@link NotificationType#FOLLOW_REQUEST} or
     *     {@link NotificationType#FOLLOW_ACCEPTED}
     * @param actorId who acted
     * @param recipientId who was told
     * @return the key
     */
    public static String followKey(NotificationType type, UUID actorId, UUID recipientId) {
        return type.name().toLowerCase(Locale.ROOT) + ":" + actorId + ":" + recipientId;
    }
}
