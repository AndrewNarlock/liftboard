package com.liftboard.gyms.domain;

/** What a user sent about gyms. Stored by name. */
public enum SubmissionKind {
    /** A gym that is missing from the map. */
    NEW_GYM,
    /** A problem with a gym on the map. */
    REPORT
}
