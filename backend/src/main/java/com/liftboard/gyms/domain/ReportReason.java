package com.liftboard.gyms.domain;

/** Why a user reported a gym. Stored by name. */
public enum ReportReason {
    /** The gym has closed. */
    CLOSED,
    /** The pin is in the wrong place. */
    WRONG_LOCATION,
    /** The name or address is wrong. */
    WRONG_DETAILS,
    /** The same gym appears twice. */
    DUPLICATE,
    /** The place is not a gym where people lift (for example a yoga studio). */
    NOT_A_GYM
}
