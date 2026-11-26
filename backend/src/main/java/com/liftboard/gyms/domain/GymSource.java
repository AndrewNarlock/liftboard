package com.liftboard.gyms.domain;

/** Where a gym's record came from. Stored by name. */
public enum GymSource {
    /** Imported from OpenStreetMap. */
    OSM,
    /** Suggested by a user and approved by a moderator. */
    USER
}
