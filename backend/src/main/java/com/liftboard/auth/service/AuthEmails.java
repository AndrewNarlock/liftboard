package com.liftboard.auth.service;

import com.liftboard.common.email.EmailMessage;
import java.time.Duration;

/** The text of every email the auth feature sends. Plain text, no links, no tracking. */
final class AuthEmails {

    private AuthEmails() {
    }

    static EmailMessage signupCode(String to, String code, Duration ttl) {
        return new EmailMessage(to, "Your LiftBoard code: " + code, """
                Welcome to LiftBoard.

                Enter this code in the app to finish creating your account:

                    %s

                It works once and expires in %d minutes. If you did not sign up, ignore this email.
                """.formatted(code, ttl.toMinutes()));
    }

    static EmailMessage signupAttemptOnExistingAccount(String to) {
        return new EmailMessage(to, "Someone tried to sign up with your email", """
                Someone tried to create a LiftBoard account with this email address, but you already
                have one.

                If it was you, sign in instead. If you forgot your password, use "Forgot password" in
                the app. If it was not you, you can ignore this email; your account is unchanged.
                """);
    }

    static EmailMessage passwordResetCode(String to, String code, Duration ttl) {
        return new EmailMessage(to, "Your LiftBoard password reset code: " + code, """
                Enter this code in the app to choose a new password:

                    %s

                It works once and expires in %d minutes. If you did not ask for this, ignore this
                email; your password is unchanged.
                """.formatted(code, ttl.toMinutes()));
    }

    static EmailMessage passwordResetForSocialAccount(String to) {
        return new EmailMessage(to, "About your LiftBoard password", """
                Someone asked to reset the password for this email address. Your LiftBoard account
                signs in with Apple or Google and has no password, so there is nothing to reset.

                Open the app and choose "Continue with Apple" or "Continue with Google".
                """);
    }

    static EmailMessage passwordChanged(String to) {
        return new EmailMessage(to, "Your LiftBoard password was changed", """
                Your LiftBoard password was just changed, and every device was signed out.

                If you did not do this, reset your password straight away from the app, and reply to
                this email so we can help.
                """);
    }
}
