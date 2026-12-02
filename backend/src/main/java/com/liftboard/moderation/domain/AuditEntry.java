package com.liftboard.moderation.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * One audit log entry, as the admin page shows it. The IP hash is never read.
 *
 * @param id the entry
 * @param actorId who did it, or {@code null}
 * @param actorUsername their username, or {@code null} (automatic, or the account is gone)
 * @param action what happened
 * @param targetType what kind of object
 * @param targetId the object's id
 * @param details extra facts as JSON, or {@code null}
 * @param createdAt when
 */
public record AuditEntry(UUID id, UUID actorId, String actorUsername, String action, String targetType,
        String targetId, String details, Instant createdAt) {
}
