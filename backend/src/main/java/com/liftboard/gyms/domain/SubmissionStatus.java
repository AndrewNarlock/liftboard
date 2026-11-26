package com.liftboard.gyms.domain;

/** Where a submission is in moderator review. Stored by name. */
public enum SubmissionStatus {
    /** Waiting for a moderator. */
    PENDING,
    /** A moderator accepted it and changed the gym data. */
    APPROVED,
    /** A moderator turned it down. */
    REJECTED
}
