package com.liftboard.gyms.domain;

/** Whether a gym is shown on the map. Stored by name. */
public enum GymStatus {
    /** Open, and shown on the map and in search. */
    ACTIVE,
    /** Closed. Kept so lifts logged there keep their gym, but hidden from the map and search. */
    CLOSED
}
