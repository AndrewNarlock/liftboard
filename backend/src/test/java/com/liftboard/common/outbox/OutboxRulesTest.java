package com.liftboard.common.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

/** Retry timing and the worker job; the database side is covered by OutboxIT. */
class OutboxRulesTest {

    @Test
    void retriesBackOffExponentiallyUpToAnHour() {
        assertThat(OutboxProcessor.retryDelay(1)).isEqualTo(Duration.ofSeconds(10));
        assertThat(OutboxProcessor.retryDelay(2)).isEqualTo(Duration.ofSeconds(20));
        assertThat(OutboxProcessor.retryDelay(3)).isEqualTo(Duration.ofSeconds(40));
        assertThat(OutboxProcessor.retryDelay(9)).isEqualTo(Duration.ofSeconds(2560));
        assertThat(OutboxProcessor.retryDelay(10)).isEqualTo(Duration.ofHours(1));
        assertThat(OutboxProcessor.retryDelay(1000)).isEqualTo(Duration.ofHours(1));
        assertThat(OutboxProcessor.retryDelay(0)).isEqualTo(Duration.ofSeconds(10));
    }

    @Test
    void theWorkerRunsDueEventsAndDeletesOldOnes() {
        OutboxProcessor processor = mock(OutboxProcessor.class);
        Instant now = Instant.parse("2026-11-27T12:00:00Z");
        when(processor.processDue(200)).thenReturn(3).thenReturn(0);
        when(processor.deleteProcessedBefore(now.minus(Duration.ofDays(7)))).thenReturn(5);
        OutboxPollJob job = new OutboxPollJob(processor, Clock.fixed(now, ZoneOffset.UTC));

        assertThat(job.runDueEvents()).isEqualTo(3);
        assertThat(job.runDueEvents()).isZero();
        assertThat(job.deleteOldEvents()).isEqualTo(5);
    }
}
