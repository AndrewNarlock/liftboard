package com.liftboard.notifications.domain;

/**
 * What a notification is about (docs/PLAN.md sections 5.3 and 14.7). Stored by name.
 */
public enum NotificationType {
    /** Someone liked the recipient's post. */
    LIKE,
    /** Someone commented on the recipient's post. */
    COMMENT,
    /** Someone started following the recipient (public profile). */
    NEW_FOLLOWER,
    /** Someone asked to follow the recipient (followers-only profile). */
    FOLLOW_REQUEST,
    /** Someone accepted the recipient's request to follow them. */
    FOLLOW_ACCEPTED,
    /** Someone passed the recipient on a gym's all-time board for a lift. */
    PASSED_ON_BOARD,
    /** A moderator removed something the recipient posted. Always on: it cannot be switched off. */
    CONTENT_REMOVED,
    /** The recipient earned an achievement (docs/adr/0021). */
    ACHIEVEMENT;

    /**
     * Returns whether the recipient can switch pushes of this type off.
     *
     * @return {@code false} only for moderation notices
     */
    public boolean switchable() {
        return this != CONTENT_REMOVED;
    }
}
