package com.liftboard.progress.domain;

/** The sections of the achievements page, in the order it shows them (docs/PLAN.md section 18.4). */
public enum AchievementCategory {
    /** First steps in the app. */
    GETTING_STARTED,
    /** Lifts logged. */
    SHOWING_UP,
    /** Weeks in a row and coming back. */
    STREAKS,
    /** Plate clubs, totals and personal bests. */
    STRENGTH,
    /** Gyms visited and places on gym boards. */
    BOARDS,
    /** Friends, followers and likes. */
    SOCIAL,
    /** Verified lifts; Premium only. */
    PREMIUM,
    /** Hidden until earned. */
    SECRET
}
