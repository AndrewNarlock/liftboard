package com.liftboard.common.audit;

/**
 * The kinds of event written to the audit log. The name is stored, so renaming one is a data
 * migration; add new events at the end.
 */
public enum AuditEvent {
    /** A new account was created (password signup or first social sign-in). */
    ACCOUNT_CREATED("user"),
    /** A rotated refresh token was presented again; its whole family was revoked. */
    REFRESH_TOKEN_REUSE("user"),
    /** The user signed out on every device. */
    LOGOUT_ALL("user"),
    /** A password reset code was used to set a new password. */
    PASSWORD_RESET("user"),
    /** The user deleted their account. */
    ACCOUNT_DELETED("user"),
    /** The scheduled job permanently removed a deleted account. */
    ACCOUNT_PURGED("user"),

    // Phase 5: staff access and moderation (docs/adr/0015, docs/adr/0016). Every moderator action
    // is recorded with the moderator as actor; automatic actions have no actor.

    /** An account was made staff, or its role or TOTP secret was changed (server command line). */
    STAFF_GRANTED("user"),
    /** An account stopped being staff (server command line). */
    STAFF_REVOKED("user"),
    /** A staff member signed in to the admin page with password and code. */
    STAFF_SIGNED_IN("user"),
    /** A staff account failed to sign in to the admin page (wrong password or code). */
    STAFF_SIGN_IN_FAILED("user"),
    /** A moderator hid a post. */
    POST_HIDDEN("post"),
    /** A moderator made a hidden post visible again. */
    POST_RESTORED("post"),
    /** A moderator hid a comment. */
    COMMENT_HIDDEN("comment"),
    /** A moderator made a hidden comment visible again. */
    COMMENT_RESTORED("comment"),
    /** A post or comment was hidden automatically after reports from several people. */
    CONTENT_AUTO_HIDDEN("content"),
    /** A moderator removed a lift (for example a fake one) from every board. */
    LIFT_REMOVED("lift"),
    /** A moderator checked a flagged lift and kept it. */
    LIFT_KEPT("lift"),
    /** A moderator banned an account. */
    USER_BANNED("user"),
    /** A moderator lifted a ban. */
    USER_UNBANNED("user"),
    /** A moderator cleared an account's display name, bio and photo. */
    PROFILE_CLEARED("user"),
    /** A moderator dismissed the open reports on something, keeping it as it is. */
    REPORTS_DISMISSED("content"),
    /** A moderator approved a gym suggestion or report. */
    GYM_SUBMISSION_APPROVED("gym_submission"),
    /** A moderator rejected a gym suggestion or report. */
    GYM_SUBMISSION_REJECTED("gym_submission");

    private final String targetType;

    AuditEvent(String targetType) {
        this.targetType = targetType;
    }

    /**
     * Returns what kind of object the event's target id refers to.
     *
     * @return for example {@code user}
     */
    public String targetType() {
        return targetType;
    }
}
