package com.liftboard.auth.domain;

/** A way to sign in. Stored by name, so renaming a constant is a data migration. */
public enum AuthProvider {
    /** Email and password. */
    PASSWORD,
    /** Sign in with Apple. */
    APPLE,
    /** Sign in with Google. */
    GOOGLE
}
