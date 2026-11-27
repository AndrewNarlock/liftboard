package com.liftboard.common.outbox;

import com.liftboard.common.id.Ids;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes outbox events (docs/PLAN.md section 6.6, docs/adr/0011). Call it inside the transaction
 * that makes the change, so the change and its event are saved together or not at all.
 *
 * <p>Right after the transaction commits, this process runs the event (see
 * {@link OutboxProcessor#onAppended}); the worker picks up anything that did not finish.
 */
@Component
public class OutboxWriter {

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /**
     * Creates the writer.
     *
     * @param jdbc the database client; it joins the caller's transaction
     * @param json writes payloads as JSON
     * @param events announces new events for processing after commit
     * @param clock the application clock
     */
    public OutboxWriter(JdbcClient jdbc, JsonMapper json, ApplicationEventPublisher events, Clock clock) {
        this.jdbc = jdbc;
        this.json = json;
        this.events = events;
        this.clock = clock;
    }

    /**
     * Saves an event in the current transaction.
     *
     * @param eventType the kind of event; handlers are chosen by it
     * @param payload a value Jackson can write; it must not hold secrets, because it is stored as is
     * @return the event's id
     * @throws org.springframework.transaction.IllegalTransactionStateException if there is no
     *     transaction, because an event written on its own could not be kept in step with its change
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID append(String eventType, Object payload) {
        Objects.requireNonNull(eventType, "eventType");
        Objects.requireNonNull(payload, "payload");
        UUID id = Ids.newId(clock);
        OffsetDateTime now = OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        jdbc.sql("""
                INSERT INTO outbox_events (id, event_type, payload, created_at, available_at)
                VALUES (:id, :type, CAST(:payload AS jsonb), :now, :now)
                """)
                .param("id", id)
                .param("type", eventType)
                .param("payload", json.writeValueAsString(payload))
                .param("now", now)
                .update();
        events.publishEvent(new OutboxAppended(id, clock.instant()));
        return id;
    }

    /**
     * Announces that an event was saved, so it can run once the transaction commits.
     *
     * @param id the event
     * @param createdAt when it was saved
     */
    public record OutboxAppended(UUID id, Instant createdAt) {
    }
}
