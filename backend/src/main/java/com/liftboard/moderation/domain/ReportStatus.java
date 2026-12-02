package com.liftboard.moderation.domain;

/** Where a report is. Stored by name. */
public enum ReportStatus {
    /** Waiting for a moderator. */
    OPEN,
    /** A moderator acted on the target (hid, removed, banned or cleared it). */
    ACTIONED,
    /** A moderator looked and kept the target as it is. */
    DISMISSED
}
