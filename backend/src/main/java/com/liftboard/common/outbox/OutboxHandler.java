package com.liftboard.common.outbox;

/**
 * Does the work for one kind of outbox event. Implement it as a Spring bean in the feature that
 * owns the work; {@link OutboxProcessor} finds every handler and calls the ones whose
 * {@link #eventType()} matches.
 *
 * <p>Handlers must be idempotent: an event can run more than once (a crash after the work but
 * before it was marked done, or two processes racing). Recomputing a value from the source of truth
 * is the easiest way to get there. A handler runs inside the processor's transaction; throwing rolls
 * its work back and the event is retried later with back-off.
 *
 * @param <T> the payload type, read from the event's JSON
 */
public interface OutboxHandler<T> {

    /**
     * Returns the event type this handler runs for.
     *
     * @return for example {@code lift.changed}
     */
    String eventType();

    /**
     * Returns the class the payload JSON is read into.
     *
     * @return a record or class that Jackson can read
     */
    Class<T> payloadType();

    /**
     * Does the work for one event.
     *
     * @param payload the event's payload
     */
    void handle(T payload);
}
