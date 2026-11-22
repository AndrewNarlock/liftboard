package com.liftboard.common.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Writes emails to the log instead of sending them. For local development and tests only, so you
 * can sign up without a mail server: the signup code appears in the API's log.
 *
 * <p>Production refuses to start with this sender (see {@code EmailConfig}), because the log would
 * then contain codes and email addresses.
 */
public class LoggingEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingEmailSender.class);

    @Override
    public void send(EmailMessage message) {
        log.warn("""
                DEVELOPMENT EMAIL (not sent)
                To: {}
                Subject: {}

                {}""", message.to(), message.subject(), message.body());
    }
}
