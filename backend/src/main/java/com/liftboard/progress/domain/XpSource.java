package com.liftboard.progress.domain;

/** Where an XP entry came from (docs/PLAN.md section 18.3). Stored by name. */
public enum XpSource {
    /** Logging a lift. */
    LIFT,
    /** The first lift of the lifter's local day. */
    FIRST_OF_DAY,
    /** A new personal best. */
    PERSONAL_BEST,
    /** Passing someone on a gym's all-time board. */
    PASSED,
    /** Taking first place on a gym's board. */
    TOOK_FIRST,
    /** A lift's video was approved. */
    VERIFIED,
    /** Unlocking an achievement. */
    ACHIEVEMENT
}
