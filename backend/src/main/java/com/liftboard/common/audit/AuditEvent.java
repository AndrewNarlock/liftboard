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
    ACCOUNT_PURGED("user");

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
