package com.liftboard.feed.service;

import com.liftboard.common.outbox.OutboxWriter;
import com.liftboard.feed.domain.PostEngagementChanged;
import com.liftboard.feed.repository.FeedQueries;
import com.liftboard.common.account.AccountDeletedEvent;
import com.liftboard.common.account.PersonalDataContributor;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The feed's part in account deletion and data export. A deleted account's posts (with their likes
 * and comments), and its likes and comments on other posts, are removed at once; the
 * other posts' counts are recounted.
 */
@Component
public class FeedAccountData implements PersonalDataContributor {

    private final FeedQueries queries;
    private final OutboxWriter outbox;

    /**
     * Creates the component.
     *
     * @param queries post, like and comment records
     * @param outbox announces count changes on other people's posts
     */
    public FeedAccountData(FeedQueries queries, OutboxWriter outbox) {
        this.queries = queries;
        this.outbox = outbox;
    }

    /**
     * Removes the deleted account's feed data, inside the deleting transaction.
     *
     * @param event the deletion
     */
    @EventListener
    public void onAccountDeleted(AccountDeletedEvent event) {
        Set<UUID> touched = new LinkedHashSet<>(queries.deleteLikesBy(event.userId()));
        touched.addAll(queries.deleteCommentsBy(event.userId()));
        queries.deletePostsBy(event.userId());
        // Recounting a post that was just deleted (one of the account's own) does nothing.
        for (UUID postId : touched) {
            outbox.append(PostEngagementChanged.EVENT_TYPE, new PostEngagementChanged(postId));
        }
    }

    @Override
    public String sectionName() {
        return "feed";
    }

    @Override
    @Transactional(readOnly = true)
    public Object exportFor(UUID userId) {
        return queries.exportFor(userId);
    }
}
