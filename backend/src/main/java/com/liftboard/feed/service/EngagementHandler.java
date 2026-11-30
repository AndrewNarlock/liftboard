package com.liftboard.feed.service;

import com.liftboard.common.outbox.OutboxHandler;
import com.liftboard.feed.domain.PostEngagementChanged;
import com.liftboard.feed.repository.FeedQueries;
import org.springframework.stereotype.Component;

/**
 * Keeps a post's like and comment counts in step with its likes and comments: for every
 * {@link PostEngagementChanged} event it recounts the post from the tables (docs/PLAN.md section
 * 5.5). Idempotent, so a repeated or late event is harmless; a deleted post is simply skipped.
 */
@Component
public class EngagementHandler implements OutboxHandler<PostEngagementChanged> {

    private final FeedQueries queries;

    /**
     * Creates the handler.
     *
     * @param queries recounts
     */
    public EngagementHandler(FeedQueries queries) {
        this.queries = queries;
    }

    @Override
    public String eventType() {
        return PostEngagementChanged.EVENT_TYPE;
    }

    @Override
    public Class<PostEngagementChanged> payloadType() {
        return PostEngagementChanged.class;
    }

    @Override
    public void handle(PostEngagementChanged payload) {
        queries.recountEngagement(payload.postId());
    }
}
