package com.liftboard.users.domain;

import java.util.Objects;
import java.util.UUID;

/**
 * Outbox payload: a follow between two people was made, accepted or removed, so both people's
 * follower, following and friend counts must be recounted. It names the pair, not the change, so
 * handling it twice or out of order still gives the right counts.
 *
 * @param followerId the person who follows (or followed)
 * @param followeeId the person followed
 */
public record FollowChanged(UUID followerId, UUID followeeId) {

    /** The outbox event type. */
    public static final String EVENT_TYPE = "follow.changed";

    /** Checks that both values are present. */
    public FollowChanged {
        Objects.requireNonNull(followerId, "followerId");
        Objects.requireNonNull(followeeId, "followeeId");
    }
}
