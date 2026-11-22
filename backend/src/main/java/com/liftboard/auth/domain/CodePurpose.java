package com.liftboard.auth.domain;

/** What a one-time code for an existing account is for. Stored by name. */
public enum CodePurpose {
    /** Setting a new password after forgetting the old one. */
    PASSWORD_RESET
}
