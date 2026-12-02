package com.liftboard.common.account;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Published inside the deleting transaction when a user deletes their account. Other features
 * listen for it and remove their own data for that user in the same transaction.
 *
 * @param userId the deleted account
 * @param deletedAt when it was deleted
 */
public record AccountDeletedEvent(UUID userId, Instant deletedAt) {

    /** Checks that both values are present. */
    public AccountDeletedEvent {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(deletedAt, "deletedAt");
    }
}
