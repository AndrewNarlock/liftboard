package com.liftboard.common.email;

/**
 * Delivers an email. Implementations block until the message is handed over; callers should use
 * {@link Mailer}, which sends in the background after the current transaction commits.
 */
public interface EmailSender {

    /**
     * Sends the message.
     *
     * @param message what to send
     * @throws RuntimeException if delivery fails
     */
    void send(EmailMessage message);
}
