package com.liftboard.lifts.domain;

import java.util.Objects;
import java.util.UUID;

/**
 * Outbox payload: a moderator removed a lift (for example as fake), so anything it earned is
 * taken back (docs/adr/0021). A lifter deleting their own lift does not write this; that only writes
 * {@link LiftChanged}.
 *
 * @param userId the lifter
 * @param liftId the removed lift
 */
public record LiftRemoved(UUID userId, UUID liftId) {

    /** The outbox event type. */
    public static final String EVENT_TYPE = "lift.removed";

    /** Checks that both values are present. */
    public LiftRemoved {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(liftId, "liftId");
    }
}
