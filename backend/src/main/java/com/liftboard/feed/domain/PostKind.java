package com.liftboard.feed.domain;

/** What kind of post it is (docs/PLAN.md section 5.5). */
public enum PostKind {
    /** Made from one of the author's lifts, showing the rank it reached at the gym. */
    RECORD,
    /** Text written by the author. */
    TEXT
}
