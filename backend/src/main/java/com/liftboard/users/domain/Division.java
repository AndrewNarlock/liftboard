package com.liftboard.users.domain;

/**
 * The leaderboard division a lifter competes in, chosen by the user. Divisions follow how lifting
 * federations run categories and avoid collecting more than needed (docs/PLAN.md section 4).
 */
public enum Division {
    /** Men's division. */
    MEN,
    /** Women's division. */
    WOMEN,
    /** Open to everyone. */
    OPEN
}
