package com.liftboard.users.domain;

/** Where a follow from one person to another stands (docs/PLAN.md section 14.1). */
public enum FollowState {
    /** No follow and no request. */
    NONE,
    /** A request to follow a followers-only profile, waiting for its owner. */
    REQUESTED,
    /** Following. */
    ACCEPTED
}
