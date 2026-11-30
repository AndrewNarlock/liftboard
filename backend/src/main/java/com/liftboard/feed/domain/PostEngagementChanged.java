package com.liftboard.feed.domain;

import java.util.Objects;
import java.util.UUID;

/**
 * Outbox payload: a post's likes or comments changed, so its counts must be recounted. It names the
 * post, not the change, so handling it twice or out of order still gives the right counts.
 *
 * @param postId the post
 */
public record PostEngagementChanged(UUID postId) {

    /** The outbox event type. */
    public static final String EVENT_TYPE = "post.engagement.changed";

    /** Checks the value. */
    public PostEngagementChanged {
        Objects.requireNonNull(postId, "postId");
    }
}
