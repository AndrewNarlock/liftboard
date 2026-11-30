package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.liftboard.common.outbox.OutboxProcessor;
import com.liftboard.common.outbox.OutboxWriter;
import com.liftboard.integration.TestBeans.RecordingOutboxHandler;
import com.liftboard.integration.TestBeans.RecordingOutboxHandler.TestEvent;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The transactional outbox against the real database (docs/PLAN.md section 6.6, docs/adr/0011). */
class OutboxIT extends IntegrationTest {

    @Autowired
    private OutboxWriter writer;

    @Autowired
    private OutboxProcessor processor;

    @Autowired
    private RecordingOutboxHandler handler;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private PlatformTransactionManager transactions;

    @Test
    void anEventRunsRightAfterItsTransactionCommits() {
        String name = UUID.randomUUID().toString();

        UUID id = new TransactionTemplate(transactions)
                .execute(status -> writer.append(RecordingOutboxHandler.TYPE, new TestEvent(name, false)));

        assertThat(handler.timesHandled(name)).isEqualTo(1);
        Map<String, Object> row = row(id);
        assertThat(row.get("processed_at")).isNotNull();
        assertThat(row.get("attempts")).isEqualTo(1);
        assertThat(processor.process(id)).as("never runs twice").isFalse();
        assertThat(handler.timesHandled(name)).isEqualTo(1);
    }

    @Test
    void writingAnEventNeedsATransaction() {
        assertThatThrownBy(() -> writer.append(RecordingOutboxHandler.TYPE, new TestEvent("x", false)))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void aRolledBackChangeLeavesNoEvent() {
        String name = UUID.randomUUID().toString();
        UUID id = new TransactionTemplate(transactions).execute(status -> {
            UUID written = writer.append(RecordingOutboxHandler.TYPE, new TestEvent(name, false));
            status.setRollbackOnly();
            return written;
        });

        assertThat(jdbc.sql("SELECT count(*) FROM outbox_events WHERE id = :id").param("id", id).query(Long.class).single())
                .isZero();
        assertThat(handler.timesHandled(name)).isZero();
    }

    @Test
    void aFailingEventIsRetriedWithBackOffAndThenGivenUp() {
        String name = UUID.randomUUID().toString();

        UUID id = new TransactionTemplate(transactions)
                .execute(status -> writer.append(RecordingOutboxHandler.TYPE, new TestEvent(name, true)));

        Map<String, Object> first = row(id);
        assertThat(first.get("attempts")).isEqualTo(1);
        assertThat(first.get("processed_at")).isNull();
        assertThat(first.get("failed_at")).isNull();
        assertThat((String) first.get("last_error")).contains("failing on purpose");
        double delaySeconds = jdbc.sql("SELECT EXTRACT(EPOCH FROM (available_at - created_at))::float8 FROM outbox_events"
                + " WHERE id = :id").param("id", id).query(Double.class).single();
        assertThat(delaySeconds).as("first retry about 10 s later").isBetween(9.0, 30.0);
        assertThat(processor.process(id)).as("not due yet").isFalse();

        for (int attempt = 2; attempt <= OutboxProcessor.MAX_ATTEMPTS; attempt++) {
            makeDue(id);
            assertThat(processor.process(id)).isFalse();
            assertThat(row(id).get("attempts")).isEqualTo(attempt);
        }

        Map<String, Object> last = row(id);
        assertThat(last.get("failed_at")).as("given up").isNotNull();
        makeDue(id);
        assertThat(processor.process(id)).isFalse();
        assertThat(row(id).get("attempts")).as("a failed event is left alone").isEqualTo(OutboxProcessor.MAX_ATTEMPTS);
    }

    @Test
    void aRetriedEventSucceedsOnceItsProblemIsFixed() {
        String name = UUID.randomUUID().toString();
        UUID id = new TransactionTemplate(transactions)
                .execute(status -> writer.append(RecordingOutboxHandler.TYPE, new TestEvent(name, true)));
        // A second back, like makeDue: the processor compares with the JVM clock, which can trail the
        // database's now() by a moment, and then the event would not be due yet.
        jdbc.sql("UPDATE outbox_events SET payload = jsonb_set(payload, '{fail}', 'false'),"
                + " available_at = now() - interval '1 second' WHERE id = :id").param("id", id).update();

        assertThat(processor.processDue(1000)).isPositive();

        assertThat(handler.timesHandled(name)).isEqualTo(1);
        assertThat(row(id).get("processed_at")).isNotNull();
        assertThat(row(id).get("attempts")).isEqualTo(2);
    }

    @Test
    void eventsWithoutAHandlerHereAreLeftForAProcessThatHasOne() {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO outbox_events (id, event_type, payload, created_at, available_at)
                VALUES (:id, 'somebody.else', '{}'::jsonb, now(), now())
                """).param("id", id).update();

        assertThat(processor.process(id)).isFalse();

        Map<String, Object> row = row(id);
        assertThat(row.get("attempts")).isEqualTo(0);
        assertThat(row.get("processed_at")).isNull();
        jdbc.sql("DELETE FROM outbox_events WHERE id = :id").param("id", id).update();
    }

    @Test
    void oldProcessedEventsAreDeleted() {
        UUID old = UUID.randomUUID();
        UUID recent = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO outbox_events (id, event_type, payload, created_at, available_at, processed_at, attempts)
                VALUES (:old, 'test.event', '{}'::jsonb, now() - interval '9 days', now() - interval '9 days',
                        now() - interval '8 days', 1),
                       (:recent, 'test.event', '{}'::jsonb, now(), now(), now(), 1)
                """).param("old", old).param("recent", recent).update();

        assertThat(processor.deleteProcessedBefore(java.time.Instant.now().minus(Duration.ofDays(7))))
                .isGreaterThanOrEqualTo(1);

        assertThat(count(old)).isZero();
        assertThat(count(recent)).isEqualTo(1);
    }

    private Map<String, Object> row(UUID id) {
        return jdbc.sql("SELECT attempts, processed_at, failed_at, available_at, last_error FROM outbox_events WHERE id = :id")
                .param("id", id).query().singleRow();
    }

    private long count(UUID id) {
        return jdbc.sql("SELECT count(*) FROM outbox_events WHERE id = :id").param("id", id).query(Long.class).single();
    }

    private void makeDue(UUID id) {
        jdbc.sql("UPDATE outbox_events SET available_at = now() - interval '1 second' WHERE id = :id")
                .param("id", id).update();
    }
}
