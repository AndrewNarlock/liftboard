package com.liftboard.users.domain;

import java.util.Objects;

/**
 * How a viewer and another person are connected, seen from the viewer (docs/PLAN.md section 14.1).
 * Friends are derived: two accepted follows in opposite directions.
 *
 * @param following the viewer's follow of the other person
 * @param followedBy the other person's follow of the viewer
 * @param blocking whether the viewer blocked the other person
 * @param blockedBy whether the other person blocked the viewer. Never sent to the viewer: the API
 *     answers as if the other person did not exist
 */
public record Relationship(FollowState following, FollowState followedBy, boolean blocking, boolean blockedBy) {

    /** Strangers: no follows either way and no blocks. */
    public static final Relationship NONE = new Relationship(FollowState.NONE, FollowState.NONE, false, false);

    /** Checks that both follow states are present. */
    public Relationship {
        Objects.requireNonNull(following, "following");
        Objects.requireNonNull(followedBy, "followedBy");
    }

    /**
     * Returns whether the two follow each other.
     *
     * @return {@code true} for friends
     */
    public boolean friends() {
        return following == FollowState.ACCEPTED && followedBy == FollowState.ACCEPTED;
    }

    /**
     * Returns whether either person blocked the other.
     *
     * @return {@code true} if there is a block in either direction
     */
    public boolean blockedEitherWay() {
        return blocking || blockedBy;
    }
}
