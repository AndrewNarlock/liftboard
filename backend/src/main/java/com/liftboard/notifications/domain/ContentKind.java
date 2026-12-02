package com.liftboard.notifications.domain;

/**
 * What kind of thing a moderator removed, for a {@link NotificationType#CONTENT_REMOVED} notice.
 * Stored by name.
 */
public enum ContentKind {
    /** A post. */
    POST,
    /** A comment. */
    COMMENT,
    /** A logged lift. */
    LIFT,
    /** The display name, bio and photo. */
    PROFILE
}
