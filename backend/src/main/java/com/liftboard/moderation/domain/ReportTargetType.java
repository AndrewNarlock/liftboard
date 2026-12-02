package com.liftboard.moderation.domain;

/**
 * What a report is about (docs/PLAN.md section 5.6: a report button on every post, comment, profile
 * and lift). Stored by name.
 */
public enum ReportTargetType {
    /** A post. */
    POST,
    /** A comment. */
    COMMENT,
    /** A profile: its name, bio, photo or behaviour. */
    USER,
    /** A logged lift, usually one that looks fake. */
    LIFT;

    /**
     * Returns whether enough reports hide this kind of target automatically until a moderator looks.
     * Only posts and comments: hiding a profile or a lift is a bigger step that waits for a person.
     *
     * @return {@code true} for posts and comments
     */
    public boolean hiddenByReports() {
        return this == POST || this == COMMENT;
    }
}
