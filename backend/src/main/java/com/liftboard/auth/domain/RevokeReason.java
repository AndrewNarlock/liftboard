package com.liftboard.auth.domain;

/** Why a refresh token was revoked. Stored by name. */
public enum RevokeReason {
    /** The user signed out on this device. */
    LOGOUT,
    /** The user signed out on every device. */
    LOGOUT_ALL,
    /** A rotated token was used again, which suggests it was stolen. */
    REUSE,
    /** The password was reset. */
    PASSWORD_RESET,
    /** The account was deleted. */
    ACCOUNT_DELETED,
    /** A moderator banned the account. */
    BANNED
}
