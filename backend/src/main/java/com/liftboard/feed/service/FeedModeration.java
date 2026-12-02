package com.liftboard.feed.service;

import com.liftboard.common.outbox.OutboxWriter;
import com.liftboard.feed.domain.PostEngagementChanged;
import com.liftboard.feed.repository.FeedQueries;
import com.liftboard.feed.repository.FeedQueries.ContentTable;
import com.liftboard.feed.repository.FeedQueries.ModeratedCommentRow;
import com.liftboard.feed.repository.FeedQueries.ModeratedPostRow;
import com.liftboard.media.service.MediaUrls;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the moderation feature needs from the feed (docs/adr/0015): who may report a post or comment,
 * reading them for the admin page even when hidden, and hiding or restoring them. Hidden posts and
 * comments are shown to nobody; nothing is deleted, so a moderator can restore them. Nothing here
 * checks roles or writes the audit log; the moderation feature does both.
 */
@Service
public class FeedModeration {

    /** Hidden automatically after reports from several people, waiting for a moderator. */
    public static final String HIDDEN_BY_REPORTS = "REPORTS";
    /** Hidden by a moderator. */
    public static final String HIDDEN_BY_MODERATOR = "MODERATOR";

    private final FeedQueries queries;
    private final OutboxWriter outbox;
    private final MediaUrls mediaUrls;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param queries post and comment records
     * @param outbox recounts a post's comments when one is hidden or restored
     * @param mediaUrls signs photo URLs for the admin page
     * @param clock the application clock
     */
    public FeedModeration(FeedQueries queries, OutboxWriter outbox, MediaUrls mediaUrls, Clock clock) {
        this.queries = queries;
        this.outbox = outbox;
        this.mediaUrls = mediaUrls;
        this.clock = clock;
    }

    /**
     * Returns the author of a post the viewer may see, so it can be reported.
     *
     * @param viewerId the viewer
     * @param postId the post
     * @return the author, or empty if the post does not exist or the viewer may not see it
     */
    @Transactional(readOnly = true)
    public Optional<UUID> reportablePostAuthor(UUID viewerId, UUID postId) {
        return queries.visibleAuthor(viewerId, postId);
    }

    /**
     * Returns the author of a comment the viewer may see, so it can be reported.
     *
     * @param viewerId the viewer
     * @param commentId the comment
     * @return the author, or empty if the comment does not exist or the viewer may not see it
     */
    @Transactional(readOnly = true)
    public Optional<UUID> reportableCommentAuthor(UUID viewerId, UUID commentId) {
        return queries.visibleCommentAuthor(viewerId, commentId);
    }

    /**
     * Reads a post for the admin page, hidden or not.
     *
     * @param postId the post
     * @return the post, or empty if it was deleted
     */
    @Transactional(readOnly = true)
    public Optional<ModeratedPost> post(UUID postId) {
        return queries.postForModeration(postId).map(this::view);
    }

    /**
     * Reads a comment for the admin page, hidden or not.
     *
     * @param commentId the comment
     * @return the comment, or empty if it was deleted
     */
    @Transactional(readOnly = true)
    public Optional<ModeratedComment> comment(UUID commentId) {
        return queries.commentForModeration(commentId).map(FeedModeration::view);
    }

    /**
     * Hides a post.
     *
     * @param postId the post
     * @param reason {@link #HIDDEN_BY_REPORTS} or {@link #HIDDEN_BY_MODERATOR}
     * @return {@code true} if anything changed
     */
    @Transactional
    public boolean hidePost(UUID postId, String reason) {
        return queries.hide(ContentTable.POSTS, postId, reason, clock.instant());
    }

    /**
     * Makes a hidden post visible again.
     *
     * @param postId the post
     * @return {@code true} if it was hidden
     */
    @Transactional
    public boolean restorePost(UUID postId) {
        return queries.restore(ContentTable.POSTS, postId);
    }

    /**
     * Hides a comment. Its post's comment count is recounted.
     *
     * @param commentId the comment
     * @param reason {@link #HIDDEN_BY_REPORTS} or {@link #HIDDEN_BY_MODERATOR}
     * @return {@code true} if anything changed
     */
    @Transactional
    public boolean hideComment(UUID commentId, String reason) {
        boolean changed = queries.hide(ContentTable.COMMENTS, commentId, reason, clock.instant());
        if (changed) {
            recountPostOf(commentId);
        }
        return changed;
    }

    /**
     * Makes a hidden comment visible again. Its post's comment count is recounted.
     *
     * @param commentId the comment
     * @return {@code true} if it was hidden
     */
    @Transactional
    public boolean restoreComment(UUID commentId) {
        boolean changed = queries.restore(ContentTable.COMMENTS, commentId);
        if (changed) {
            recountPostOf(commentId);
        }
        return changed;
    }

    private void recountPostOf(UUID commentId) {
        queries.commentForModeration(commentId).ifPresent(c ->
                outbox.append(PostEngagementChanged.EVENT_TYPE, new PostEngagementChanged(c.postId())));
    }

    private ModeratedPost view(ModeratedPostRow p) {
        return new ModeratedPost(p.id(), p.authorId(), p.authorUsername(), p.kind(), p.body(),
                mediaUrls.signedUrl(p.photoKey()), p.audience(), p.gymName(), p.liftType(), p.weightKg(), p.reps(),
                p.createdAt(), p.hiddenAt(), p.hiddenReason());
    }

    private static ModeratedComment view(ModeratedCommentRow c) {
        return new ModeratedComment(c.id(), c.postId(), c.authorId(), c.authorUsername(), c.body(), c.createdAt(),
                c.hiddenAt(), c.hiddenReason());
    }

    /**
     * A post as a moderator sees it.
     *
     * @param id the post
     * @param authorId the author
     * @param authorUsername the author's username
     * @param kind {@code RECORD} or {@code TEXT}
     * @param body the text, or {@code null}
     * @param photoUrl a short-lived photo URL, or {@code null}
     * @param audience {@code PUBLIC} or {@code FOLLOWERS}
     * @param gymName the gym's name, or {@code null}
     * @param liftType a record post's lift, or {@code null}
     * @param weightKg a record post's weight, or {@code null}
     * @param reps a record post's reps, or {@code null}
     * @param createdAt when it was posted
     * @param hiddenAt when it was hidden, or {@code null}
     * @param hiddenReason {@code REPORTS} or {@code MODERATOR}, or {@code null}
     */
    public record ModeratedPost(UUID id, UUID authorId, String authorUsername, String kind, String body,
            String photoUrl, String audience, String gymName, String liftType, BigDecimal weightKg, Integer reps,
            Instant createdAt, Instant hiddenAt, String hiddenReason) {
    }

    /**
     * A comment as a moderator sees it.
     *
     * @param id the comment
     * @param postId the post it is on
     * @param authorId the author
     * @param authorUsername the author's username
     * @param body the text
     * @param createdAt when it was written
     * @param hiddenAt when it was hidden, or {@code null}
     * @param hiddenReason {@code REPORTS} or {@code MODERATOR}, or {@code null}
     */
    public record ModeratedComment(UUID id, UUID postId, UUID authorId, String authorUsername, String body,
            Instant createdAt, Instant hiddenAt, String hiddenReason) {
    }
}
