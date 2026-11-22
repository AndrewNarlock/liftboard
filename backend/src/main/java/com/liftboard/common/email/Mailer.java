package com.liftboard.common.email;

import java.util.concurrent.Executor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Sends email in the background, after the current database transaction commits.
 *
 * <p>Two reasons: a code is never emailed for a change that was rolled back, and a slow mail
 * server never slows down or changes the timing of an API response (timing differences could
 * reveal whether an email address has an account).
 */
@Component
public class Mailer {

    private static final Logger log = LoggerFactory.getLogger(Mailer.class);

    private final EmailSender sender;
    private final Executor executor;

    /**
     * Creates the mailer.
     *
     * @param sender delivers the messages
     * @param executor runs deliveries off the request thread
     */
    public Mailer(EmailSender sender, @Qualifier("mailExecutor") Executor executor) {
        this.sender = sender;
        this.executor = executor;
    }

    /**
     * Queues a message. Inside a transaction it is sent after the commit, and dropped on rollback;
     * outside one it is sent right away in the background.
     *
     * @param message what to send
     */
    public void send(EmailMessage message) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatch(message);
                }
            });
        } else {
            dispatch(message);
        }
    }

    private void dispatch(EmailMessage message) {
        executor.execute(() -> {
            try {
                sender.send(message);
            } catch (RuntimeException e) {
                // The address is not logged; the subject is enough to find the kind of email.
                log.error("Could not send email '{}'", message.subject(), e);
            }
        });
    }
}
