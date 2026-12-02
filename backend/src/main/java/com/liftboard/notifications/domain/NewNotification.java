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
 * @param liftType the lift it is about ({@code SQUAT}, {@code BENCH}, {@code DEADLIFT} or
 *     {@code OHP}), or {@code null}
 * @param contentKind what was removed, for {@link NotificationType#CONTENT_REMOVED}, or {@code null}
 * @param dedupKey a key that is the same for the same event, or {@code null} if every write is new
 */
public record NewNotification(UUID recipientId, NotificationType type, UUID actorId, UUID postId, UUID commentId,
        UUID gymId, String liftType, ContentKind contentKind, String dedupKey) {

    /** Checks the required values and that nobody notifies themselves. */
    public NewNotification {
        Objects.requireNonNull(recipientId, "recipientId");
        Objects.requireNonNull(type, "type");
        if (recipientId.equals(actorId)) {
            throw new IllegalArgumentException("a notification cannot be about the recipient's own action");
        }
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
