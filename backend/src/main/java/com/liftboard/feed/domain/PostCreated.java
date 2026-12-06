package com.liftboard.feed.domain;

import java.util.Objects;
import java.util.UUID;

/**
 * Outbox payload: someone wrote a post (docs/adr/0021).
 *
 * @param userId the author
 * @param postId the post
 */
public record PostCreated(UUID userId, UUID postId) {

    /** The outbox event type. */
    public static final String EVENT_TYPE = "post.created";

    /** Checks that both values are present. */
    public PostCreated {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(postId, "postId");
    }
}
