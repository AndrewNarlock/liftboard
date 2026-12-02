package com.liftboard.feed.service;

import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.id.Ids;
import com.liftboard.common.outbox.OutboxWriter;
import com.liftboard.common.pagination.KeysetCursor;
import com.liftboard.common.ratelimit.RateLimit;
import com.liftboard.common.ratelimit.RateLimiter;
import com.liftboard.common.text.ContentFilter;
import com.liftboard.common.text.Text;
import com.liftboard.feed.domain.Comment;
import com.liftboard.feed.domain.CommentRow;
import com.liftboard.feed.domain.PostEngagementChanged;
import com.liftboard.feed.repository.CommentRepository;
import com.liftboard.feed.repository.FeedQueries;
import com.liftboard.feed.service.FeedViews.CommentPage;
import com.liftboard.feed.service.FeedViews.CommentView;
import com.liftboard.notifications.domain.NewNotification;
import com.liftboard.notifications.service.Notifier;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Likes and comments (docs/PLAN.md section 5.5). Both need a post the caller may see. Counts are
 * recounted by the outbox right after commit ({@link EngagementHandler}), while the app shows the
 * change at once. The post's author is notified of likes and comments (docs/adr/0017); comments
 * pass the slur and spam filter (docs/adr/0015).
 */
@Service
public class EngagementService {

    /** Links allowed in a comment before it counts as spam. */
    static final int MAX_COMMENT_LINKS = 2;
    /** The same comment text this many times in an hour counts as spam. */
    static final int MAX_REPEATED_COMMENTS = 3;
    private static final String COMMENT_CURSOR = "cm";

    private final FeedQueries queries;
    private final CommentRepository comments;
    private final OutboxWriter outbox;
    private final PostViewMapper mapper;
    private final Notifier notifier;
    private final RateLimiter rateLimiter;
    private final RateLimit likesPerHour;
    private final RateLimit commentsPerHour;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param queries likes and comment lists
     * @param comments comment records
     * @param outbox announces changes, so counts are recounted
     * @param mapper paging helpers and author views
     * @param notifier tells post authors about likes and comments
     * @param rateLimiter the hourly limits
     * @param properties the hourly limits' sizes
     * @param clock the application clock
     */
    public EngagementService(FeedQueries queries, CommentRepository comments, OutboxWriter outbox,
            PostViewMapper mapper, Notifier notifier, RateLimiter rateLimiter, FeedProperties properties, Clock clock) {
        this.queries = queries;
        this.comments = comments;
        this.outbox = outbox;
        this.mapper = mapper;
        this.notifier = notifier;
        this.rateLimiter = rateLimiter;
        this.likesPerHour = new RateLimit("like-user", properties.likesPerHour(), Duration.ofHours(1));
        this.commentsPerHour = new RateLimit("comment-user", properties.commentsPerHour(), Duration.ofHours(1));
        this.clock = clock;
    }

    /**
     * Likes a post. Liking it again changes nothing.
     *
     * @param userId the caller
     * @param postId the post
     * @throws ApiException {@code NOT_FOUND} if the caller may not see the post; {@code RATE_LIMITED}
     *     past the hourly limit
     */
    @Transactional
    public void like(UUID userId, UUID postId) {
        UUID author = requireVisible(userId, postId);
        rateLimiter.consume(likesPerHour, userId.toString());
        if (queries.like(postId, userId, clock.instant())) {
            outbox.append(PostEngagementChanged.EVENT_TYPE, new PostEngagementChanged(postId));
            if (!author.equals(userId)) {
                notifier.notify(NewNotification.like(userId, author, postId));
            }
        }
    }

    /**
     * Removes the caller's like. Removing it again changes nothing.
     *
     * @param userId the caller
     * @param postId the post
     * @throws ApiException {@code NOT_FOUND} if the caller may not see the post; {@code RATE_LIMITED}
     *     past the hourly limit
     */
    @Transactional
    public void unlike(UUID userId, UUID postId) {
        requireVisible(userId, postId);
        rateLimiter.consume(likesPerHour, userId.toString());
        if (queries.unlike(postId, userId)) {
            outbox.append(PostEngagementChanged.EVENT_TYPE, new PostEngagementChanged(postId));
            notifier.retractLike(userId, postId);
        }
    }

    /**
     * Writes a comment on a post.
     *
     * @param userId the caller
     * @param postId the post
     * @param body the text
     * @return the new comment
     * @throws ApiException {@code NOT_FOUND} if the caller may not see the post;
     *     {@code VALIDATION_FAILED} for an empty or too long text; {@code RATE_LIMITED} past the
     *     hourly limit
     */
    @Transactional
    public CommentView comment(UUID userId, UUID postId, String body) {
        UUID author = requireVisible(userId, postId);
        String text = Text.multiLine(body);
        if (text == null || text.length() > Comment.MAX_BODY) {
            throw PostViewMapper.invalid("body", "must be 1 to " + Comment.MAX_BODY + " characters");
        }
        ContentFilter.standard().check(text, MAX_COMMENT_LINKS).ifPresent(problem -> {
            throw PostViewMapper.invalid("body", problem.message());
        });
        Instant now = clock.instant();
        if (queries.countSameComments(userId, text, now.minus(Duration.ofHours(1))) >= MAX_REPEATED_COMMENTS) {
            throw PostViewMapper.invalid("body", ContentFilter.Problem.SPAM.message());
        }
        rateLimiter.consume(commentsPerHour, userId.toString());
        Comment saved = comments.saveAndFlush(new Comment(Ids.newId(clock), postId, userId, text, now));
        outbox.append(PostEngagementChanged.EVENT_TYPE, new PostEngagementChanged(postId));
        if (!author.equals(userId)) {
            notifier.notify(NewNotification.comment(userId, author, postId, saved.id()));
        }
        return queries.comment(saved.id()).map(c -> view(c, userId))
                .orElseThrow(() -> new IllegalStateException("a new comment must be readable"));
    }

    /**
     * Deletes a comment. Its author and the post's author may delete it.
     *
     * @param userId the caller
     * @param commentId the comment
     * @throws ApiException {@code NOT_FOUND} if there is no such comment or the caller may not delete
     *     it; the two cases look the same
     */
    @Transactional
    public void deleteComment(UUID userId, UUID commentId) {
        CommentRow comment = queries.comment(commentId).filter(c -> canDelete(c, userId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Comment not found."));
        comments.deleteById(comment.id());
        comments.flush();
        outbox.append(PostEngagementChanged.EVENT_TYPE, new PostEngagementChanged(comment.postId()));
    }

    /**
     * Lists a post's comments, oldest first, leaving out anyone in a block with the caller.
     *
     * @param userId the caller
     * @param postId the post
     * @param cursor where the previous page ended, or {@code null}
     * @param limit comments per page, or {@code null} for the default
     * @return one page
     * @throws ApiException {@code NOT_FOUND} if the caller may not see the post;
     *     {@code VALIDATION_FAILED} for a bad cursor or limit
     */
    @Transactional(readOnly = true)
    public CommentPage comments(UUID userId, UUID postId, String cursor, Integer limit) {
        int rows = mapper.limit(limit);
        KeysetCursor after = PostViewMapper.cursor(COMMENT_CURSOR, cursor);
        requireVisible(userId, postId);
        List<CommentRow> found = queries.comments(userId, postId, after, rows + 1);
        boolean more = found.size() > rows;
        List<CommentRow> page = more ? found.subList(0, rows) : found;
        String next = more ? new KeysetCursor(COMMENT_CURSOR, page.getLast().createdAt(), page.getLast().id()).encode()
                : null;
        return new CommentPage(page.stream().map(c -> view(c, userId)).toList(), next);
    }

    private UUID requireVisible(UUID userId, UUID postId) {
        return queries.visibleAuthor(userId, postId).orElseThrow(PostService::noSuchPost);
    }

    private CommentView view(CommentRow c, UUID viewerId) {
        return new CommentView(c.id(), mapper.author(c.authorUsername(), c.authorDisplayName(), c.authorAvatarKey()),
                c.body(), canDelete(c, viewerId), c.createdAt());
    }

    private static boolean canDelete(CommentRow c, UUID userId) {
        return c.authorId().equals(userId) || c.postAuthorId().equals(userId);
    }
}
