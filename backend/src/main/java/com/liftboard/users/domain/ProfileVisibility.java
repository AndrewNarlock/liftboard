package com.liftboard.users.domain;

/** Who can see a profile's lifts, posts and lists (docs/PLAN.md section 14.2). */
public enum ProfileVisibility {
    /** Everyone signed in. */
    PUBLIC,
    /** Only accepted followers. Others see the username, display name and avatar only. */
    FOLLOWERS
}
