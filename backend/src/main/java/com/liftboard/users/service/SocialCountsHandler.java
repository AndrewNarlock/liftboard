package com.liftboard.users.service;

import com.liftboard.common.outbox.OutboxHandler;
import com.liftboard.users.domain.FollowChanged;
import com.liftboard.users.repository.SocialQueries;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Keeps follower, following and friend counts in step with {@code follows}: for every
 * {@link FollowChanged} event it recounts both people from the table (docs/PLAN.md section 14.3).
 * Idempotent, so a repeated or late event is harmless.
 */
@Component
public class SocialCountsHandler implements OutboxHandler<FollowChanged> {

    private final SocialQueries social;

    /**
     * Creates the handler.
     *
     * @param social recounts
     */
    public SocialCountsHandler(SocialQueries social) {
        this.social = social;
    }

    @Override
    public String eventType() {
        return FollowChanged.EVENT_TYPE;
    }

    @Override
    public Class<FollowChanged> payloadType() {
        return FollowChanged.class;
    }

    @Override
    public void handle(FollowChanged payload) {
        // Always lock the lower id first, so two events for the same pair cannot deadlock.
        UUID first = payload.followerId();
        UUID second = payload.followeeId();
        if (first.compareTo(second) > 0) {
            UUID swap = first;
            first = second;
            second = swap;
        }
        social.recount(first);
        social.recount(second);
    }
}
