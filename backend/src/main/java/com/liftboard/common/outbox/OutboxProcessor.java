package com.liftboard.common.outbox;

import com.liftboard.common.outbox.OutboxWriter.OutboxAppended;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs outbox events through their {@link OutboxHandler}s (docs/PLAN.md section 6.6,
 * docs/adr/0011).
 *
 * <p>Each event runs in its own transaction together with the work of its handlers, and is marked
 * processed in that same transaction, so work and bookkeeping commit together. Events are claimed
 * with {@code FOR UPDATE SKIP LOCKED}, so the API and the worker never run the same event at the
 * same time. A failed event is retried with exponential back-off and given up after
 * {@link #MAX_ATTEMPTS}. A process only claims event types it has a handler for, so an older
 * process never fails an event that a newer one knows how to handle.
 */
@Component
public class OutboxProcessor {

    private static final Logger log = LoggerFactory.getLogger(OutboxProcessor.class);

    /** After this many failures an event is marked failed and left for a person to look at. */
    public static final int MAX_ATTEMPTS = 10;
    /** The wait before the first retry; it doubles each time. */
    static final Duration FIRST_RETRY = Duration.ofSeconds(10);
    /** The longest wait between retries. */
    static final Duration MAX_RETRY = Duration.ofHours(1);
    private static final int MAX_ERROR_LENGTH = 1000;

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final TransactionTemplate newTransaction;
    private final Map<String, List<OutboxHandler<?>>> handlers;
    private final Clock clock;

    /**
     * Creates the processor.
     *
     * @param jdbc the database client
     * @param json reads payloads
     * @param transactions starts one new transaction per event
     * @param handlers every handler in the application
     * @param clock the application clock
     */
    public OutboxProcessor(JdbcClient jdbc, JsonMapper json, PlatformTransactionManager transactions,
            List<OutboxHandler<?>> handlers, Clock clock) {
        this.jdbc = jdbc;
        this.json = json;
        this.newTransaction = new TransactionTemplate(transactions);
        // After commit the old transaction's resources are still bound; a new one keeps them apart.
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        Map<String, List<OutboxHandler<?>>> byType = new LinkedHashMap<>();
        for (OutboxHandler<?> handler : handlers) {
            byType.computeIfAbsent(handler.eventType(), unused -> new ArrayList<>()).add(handler);
        }
        byType.replaceAll((type, list) -> List.copyOf(list));
        this.handlers = Map.copyOf(byType);
        this.clock = clock;
    }

    /**
     * Runs an event as soon as the transaction that wrote it commits, so its effects show up
     * straight away. Failures are only logged: the event stays in the table and the worker retries it.
     *
     * @param appended the event that was written
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAppended(OutboxAppended appended) {
        try {
            process(appended.id());
        } catch (RuntimeException e) {
            log.warn("Outbox event {} will be retried by the worker", appended.id(), e);
        }
    }

    /**
     * Runs one event now if it is due and no other process holds it.
     *
     * @param id the event
     * @return {@code true} if it ran and was marked processed
     */
    public boolean process(UUID id) {
        return runNext(Optional.of(id)) == Outcome.PROCESSED;
    }

    /**
     * Runs due events, oldest first, one transaction each.
     *
     * @param max the most events to run
     * @return how many ran successfully
     */
    public int processDue(int max) {
        int processed = 0;
        for (int i = 0; i < max; i++) {
            Outcome outcome = runNext(Optional.empty());
            if (outcome == Outcome.NONE) {
                break;
            }
            if (outcome == Outcome.PROCESSED) {
                processed++;
            }
        }
        return processed;
    }

    /**
     * Deletes processed events, which are only kept for a while to help with debugging.
     *
     * @param cutoff events processed before this time are deleted
     * @return how many were deleted
     */
    public int deleteProcessedBefore(Instant cutoff) {
        Integer deleted = newTransaction.execute(status -> jdbc.sql(
                        "DELETE FROM outbox_events WHERE processed_at IS NOT NULL AND processed_at < :cutoff")
                .param("cutoff", utc(cutoff))
                .update());
        return deleted == null ? 0 : deleted;
    }

    private Outcome runNext(Optional<UUID> only) {
        if (handlers.isEmpty()) {
            return Outcome.NONE;
        }
        AtomicReference<Claimed> claimed = new AtomicReference<>();
        try {
            Outcome outcome = newTransaction.execute(status -> {
                Optional<Claimed> next = claim(only);
                if (next.isEmpty()) {
                    return Outcome.NONE;
                }
                claimed.set(next.get());
                for (OutboxHandler<?> handler : handlers.get(next.get().type())) {
                    dispatch(handler, next.get().payload());
                }
                jdbc.sql("UPDATE outbox_events SET processed_at = :now, attempts = attempts + 1 WHERE id = :id")
                        .param("now", utc(clock.instant()))
                        .param("id", next.get().id())
                        .update();
                return Outcome.PROCESSED;
            });
            return outcome == null ? Outcome.NONE : outcome;
        } catch (RuntimeException e) {
            Claimed failed = claimed.get();
            if (failed == null) {
                throw e;
            }
            recordFailure(failed, e);
            return Outcome.FAILED;
        }
    }

    private Optional<Claimed> claim(Optional<UUID> only) {
        String sql = "SELECT id, event_type, payload::text AS payload, attempts FROM outbox_events"
                + " WHERE processed_at IS NULL AND failed_at IS NULL AND available_at <= :now"
                + " AND event_type IN (:types)"
                + (only.isPresent() ? " AND id = :id" : "")
                + " ORDER BY available_at, id LIMIT 1 FOR UPDATE SKIP LOCKED";
        JdbcClient.StatementSpec statement = jdbc.sql(sql)
                .param("now", utc(clock.instant()))
                .param("types", List.copyOf(handlers.keySet()));
        if (only.isPresent()) {
            statement = statement.param("id", only.get());
        }
        return statement.query((rs, row) -> new Claimed(rs.getObject("id", UUID.class), rs.getString("event_type"),
                rs.getString("payload"), rs.getInt("attempts"))).optional();
    }

    private <T> void dispatch(OutboxHandler<T> handler, String payload) {
        handler.handle(json.readValue(payload, handler.payloadType()));
    }

    private void recordFailure(Claimed event, RuntimeException error) {
        int attempts = event.attempts() + 1;
        Instant now = clock.instant();
        boolean giveUp = attempts >= MAX_ATTEMPTS;
        String message = error.getClass().getSimpleName() + ": " + error.getMessage();
        if (message.length() > MAX_ERROR_LENGTH) {
            message = message.substring(0, MAX_ERROR_LENGTH);
        }
        if (giveUp) {
            log.error("Outbox event {} ({}) failed {} times and was given up", event.id(), event.type(), attempts,
                    error);
        } else {
            log.warn("Outbox event {} ({}) failed, attempt {}", event.id(), event.type(), attempts, error);
        }
        String errorText = message;
        newTransaction.executeWithoutResult(status -> jdbc.sql("""
                        UPDATE outbox_events
                        SET attempts = :attempts, last_error = :error, available_at = :next,
                            failed_at = CASE WHEN :giveUp THEN CAST(:now AS timestamptz) END
                        WHERE id = :id AND processed_at IS NULL
                        """)
                .param("attempts", attempts)
                .param("error", errorText)
                .param("next", utc(now.plus(retryDelay(attempts))))
                .param("giveUp", giveUp)
                .param("now", utc(now))
                .param("id", event.id())
                .update());
    }

    /**
     * Returns how long to wait before the next try.
     *
     * @param attempts how many tries have failed so far, at least 1
     * @return 10 s after the first failure, doubling each time, at most an hour
     */
    static Duration retryDelay(int attempts) {
        int doublings = Math.min(Math.max(attempts - 1, 0), 20);
        Duration delay = FIRST_RETRY.multipliedBy(1L << doublings);
        return delay.compareTo(MAX_RETRY) > 0 ? MAX_RETRY : delay;
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private enum Outcome { NONE, PROCESSED, FAILED }

    private record Claimed(UUID id, String type, String payload, int attempts) {
    }
}
