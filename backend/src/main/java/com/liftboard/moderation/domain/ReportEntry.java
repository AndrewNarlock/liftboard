package com.liftboard.moderation.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * One report, as a moderator sees it.
 *
 * @param id the report
 * @param reporterUsername who reported
 * @param reason why
 * @param details their note, or {@code null}
 * @param status where it is
 * @param createdAt when
 * @param resolvedAt when a moderator decided, or {@code null}
 */
public record ReportEntry(UUID id, String reporterUsername, ReportReason reason, String details,
        ReportStatus status, Instant createdAt, Instant resolvedAt) {
}
