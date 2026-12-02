package com.liftboard.notifications.service;

import com.liftboard.common.id.Ids;
import com.liftboard.notifications.domain.PushMessages;
import com.liftboard.notifications.domain.PushMessages.PushMessage;
import com.liftboard.notifications.repository.NotificationQueries;
import com.liftboard.notifications.repository.NotificationQueries.PendingRow;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Turns waiting notifications into pushes, batched and capped (docs/PLAN.md sections 5.3 and 14.7,
 * docs/adr/0017).
 *
 * <p>For each person with waiting notifications: notifications whose type they switched off, or
 * whose actor they can no longer see, are left in the in-app list only. If their last push was less
 * than {@code min-gap} ago, the rest wait, so what arrives in between goes out together. If they
 * already had {@code daily-limit} pushes in the last 24 hours, the rest stay in the in-app list
 * only. Otherwise everything waiting becomes one push.
 *
 * <p>Decisions are made and saved in one transaction, with the rows locked so two processes never
 * push the same notification; the push itself goes out after commit. A push that fails to send is
 * not retried: the notification is still in the list.
 */
@Service
public class PushDispatcher {

    private static final Logger log = LoggerFactory.getLogger(PushDispatcher.class);
    private static final Duration DAY = Duration.ofDays(1);

    private final NotificationQueries queries;
    private final PushSender sender;
    private final NotificationProperties properties;
    private final TransactionTemplate transaction;
    private final Clock clock;

    /**
     * Creates the dispatcher.
     *
     * @param queries notification records
     * @param sender delivers pushes
     * @param properties the batching settings
     * @param transactions one transaction per person
     * @param clock the application clock
     */
    public PushDispatcher(NotificationQueries queries, PushSender sender, NotificationProperties properties,
            PlatformTransactionManager transactions, Clock clock) {
        this.queries = queries;
        this.sender = sender;
        this.properties = properties;
        this.transaction = new TransactionTemplate(transactions);
        this.clock = clock;
    }

    /**
     * Handles everyone whose notifications are due.
     *
     * @return how many pushes were sent
     */
    public int runOnce() {
        Instant due = clock.instant().minus(properties.push().delay());
        List<UUID> recipients = queries.recipientsWithPendingPushes(due, properties.push().batchSize());
        int sent = 0;
        for (UUID recipient : recipients) {
            try {
                Optional<Delivery> delivery = transaction.execute(status -> prepare(recipient));
                if (delivery != null && delivery.isPresent()) {
                    deliver(delivery.get());
                    sent++;
                }
            } catch (RuntimeException e) {
                log.warn("Push batch for user {} failed; it will be tried again", recipient, e);
            }
        }
        return sent;
    }

    /**
     * Decides what to do with one person's waiting notifications and saves the decision. Runs in the
     * caller's transaction.
     *
     * @param recipient the person
     * @return the push to send after commit, or empty
     */
    Optional<Delivery> prepare(UUID recipient) {
        List<PendingRow> rows = queries.lockPending(recipient);
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        if (!queries.recipientActive(recipient)) {
            queries.markPush(ids(rows), "SKIPPED");
            return Optional.empty();
        }
        List<PendingRow> unwanted = rows.stream().filter(r -> !r.pushEnabled() || !r.actorVisible()).toList();
        List<PendingRow> wanted = rows.stream().filter(r -> r.pushEnabled() && r.actorVisible()).toList();
        queries.markPush(ids(unwanted), "SKIPPED");
        if (wanted.isEmpty()) {
            return Optional.empty();
        }
        List<String> tokens = queries.tokens(recipient);
        if (tokens.isEmpty()) {
            queries.markPush(ids(wanted), "SKIPPED");
            return Optional.empty();
        }
        Instant now = clock.instant();
        Optional<Instant> last = queries.lastPush(recipient);
        if (last.isPresent() && last.get().isAfter(now.minus(properties.push().minGap()))) {
            return Optional.empty(); // Wait, and send everything together after the gap.
        }
        if (queries.pushesSince(recipient, now.minus(DAY)) >= properties.push().dailyLimit()) {
            queries.markPush(ids(wanted), "SKIPPED");
            return Optional.empty();
        }
        PushMessage message = PushMessages.compose(wanted.stream().map(PendingRow::item).toList());
        queries.markPush(ids(wanted), "SENT");
        queries.recordPush(Ids.newId(clock), recipient, now, wanted.size());
        return Optional.of(new Delivery(tokens, message));
    }

    private void deliver(Delivery delivery) {
        for (String gone : sender.send(delivery.tokens(), delivery.message())) {
            queries.deleteTokenEverywhere(gone);
        }
    }

    private static List<UUID> ids(List<PendingRow> rows) {
        return rows.stream().map(r -> r.item().id()).toList();
    }

    /**
     * A push ready to go.
     *
     * @param tokens the person's devices
     * @param message the message
     */
    record Delivery(List<String> tokens, PushMessage message) {
    }
}
