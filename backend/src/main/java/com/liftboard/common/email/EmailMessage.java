package com.liftboard.common.email;

import java.util.Objects;

/**
 * One plain-text email.
 *
 * @param to the recipient's address
 * @param subject the subject line
 * @param body the plain-text body, which may hold a code
 */
public record EmailMessage(String to, String subject, String body) {

    /** Checks that every part is present. */
    public EmailMessage {
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(body, "body");
    }

    /** Never prints the recipient or the body. */
    @Override
    public String toString() {
        return "EmailMessage[subject=" + subject + "]";
    }
}
