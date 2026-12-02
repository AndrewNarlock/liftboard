package com.liftboard.feed.service;

import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.id.Ids;
import com.liftboard.common.ratelimit.RateLimit;
import com.liftboard.common.ratelimit.RateLimiter;
import com.liftboard.common.text.ContentFilter;
import com.liftboard.common.text.Text;
import com.liftboard.feed.domain.Post;
import com.liftboard.feed.domain.PostAudience;
import com.liftboard.feed.repository.FeedQueries;
import com.liftboard.feed.repository.PostRepository;
import com.liftboard.feed.service.FeedViews.NewPost;
import com.liftboard.feed.service.FeedViews.PostPage;
import com.liftboard.feed.service.FeedViews.PostView;
import com.liftboard.gyms.service.GymMapService;
import com.liftboard.leaderboard.service.LeaderboardService;
import com.liftboard.leaderboard.service.LeaderboardViews.RankChange;
import com.liftboard.lifts.domain.LiftSummary;
import com.liftboard.lifts.service.LiftService;
import com.liftboard.media.service.UploadService;
import com.liftboard.users.service.ProfileService;
import com.liftboard.users.service.ProfileViews.ActivityAccess;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Making, reading and deleting posts (docs/PLAN.md section 5.5). The author always comes from the
 * access token; only the author can delete a post.
 *
 * <p>A record post is made only when the lifter chooses to post a lift ("Post it"); it is never
 * automatic. It keeps the rank change at that moment, so it reads the same later.
 *
 * <p>Each post is for everyone or for followers only (docs/adr/0014). A post for everyone shows on
 * the Nearby tab around its gym, so it needs one; only a public profile can make one. Without a
 * choice, a post with a gym by a public profile is for everyone, and any other is for followers.
 */
@Service
public class PostService {

    /** Links allowed in a post before it counts as spam. */
    static final int MAX_POST_LINKS = 2;
    /** The same post text again within this time is refused as a duplicate. */
    static final Duration DUPLICATE_WINDOW = Duration.ofDays(1);

    private final PostRepository posts;
    private final FeedQueries queries;
    private final LiftService lifts;
    private final LeaderboardService leaderboards;
    private final GymMapService gyms;
    private final UploadService uploads;
    private final ProfileService profiles;
    private final PostViewMapper mapper;
    private final RateLimiter rateLimiter;
    private final RateLimit postsPerDay;
    private final TransactionTemplate inTransaction;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param posts post records
     * @param queries post reads
     * @param lifts checks that a lift is the caller's
     * @param leaderboards the rank change for a record post
     * @param gyms checks a text post's gym
     * @param uploads finishes photo uploads and deletes photos
     * @param profiles who may see whose posts, and who may post for everyone
     * @param mapper turns rows into views
     * @param rateLimiter the daily post limit
     * @param properties the daily post limit's size
     * @param transactions runs the saving step in a transaction
     * @param clock the application clock
     */
    public PostService(PostRepository posts, FeedQueries queries, LiftService lifts, LeaderboardService leaderboards,
            GymMapService gyms, UploadService uploads, ProfileService profiles, PostViewMapper mapper,
            RateLimiter rateLimiter, FeedProperties properties, PlatformTransactionManager transactions, Clock clock) {
        this.posts = posts;
        this.queries = queries;
        this.lifts = lifts;
        this.leaderboards = leaderboards;
        this.gyms = gyms;
        this.uploads = uploads;
        this.profiles = profiles;
        this.mapper = mapper;
        this.rateLimiter = rateLimiter;
        this.postsPerDay = new RateLimit("post-user", properties.postsPerDay(), Duration.ofDays(1));
        this.inTransaction = new TransactionTemplate(transactions);
        this.clock = clock;
    }

    /**
     * Makes a post for the caller: a record post from one of their lifts, or a text post.
     *
     * @param userId the caller
     * @param request the post
     * @return the new post
     * @throws ApiException {@code VALIDATION_FAILED} for a bad body, a text post with nothing in it,
     *     a record post with a photo or gym, a post for everyone without a gym, or a post for everyone
     *     from a followers-only profile; {@code NOT_FOUND} for a lift that is not the caller's,
     *     an unknown gym, or an upload that is not the caller's; {@code CONFLICT} if the lift was
     *     already posted; {@code RATE_LIMITED} past the daily limit
     */
    // Not one transaction: a photo is checked and stored in its own transaction first, so a rejected
    // upload stays rejected (it cannot be retried) even though the request fails.
    public PostView create(UUID userId, NewPost request) {
        String body = request.body() == null ? null : Text.multiLine(request.body());
        try {
            Post.checkBody(body);
        } catch (IllegalArgumentException e) {
            throw PostViewMapper.invalid("body", "must be at most " + Post.MAX_BODY + " characters");
        }
        ContentFilter.standard().check(body, MAX_POST_LINKS).ifPresent(problem -> {
            throw PostViewMapper.invalid("body", problem.message());
        });
        if (body != null && queries.countSamePosts(userId, body, clock.instant().minus(DUPLICATE_WINDOW)) > 0) {
            throw PostViewMapper.invalid("body", "you already posted this today");
        }
        if (request.liftId() != null) {
            return inTransaction.execute(status -> save(userId, recordPost(userId, request, body, clock.instant())));
        }
        PostAudience audience = audience(userId, request.audience(), request.gymId() != null);
        String photoKey = textPostPhoto(userId, request, body);
        try {
            return inTransaction.execute(status -> save(userId,
                    Post.text(Ids.newId(clock), userId, body, photoKey, request.gymId(), audience, clock.instant())));
        } catch (RuntimeException e) {
            if (photoKey != null) {
                uploads.deleteMediaAfterCommit(photoKey); // no transaction here, so it is deleted at once
            }
            throw e;
        }
    }

    private PostView save(UUID userId, Post post) {
        posts.saveAndFlush(post);
        return queries.post(userId, post.id()).map(p -> mapper.view(p, userId))
                .orElseThrow(() -> new IllegalStateException("a new post must be visible to its author"));
    }

    private Post recordPost(UUID userId, NewPost request, String caption, Instant now) {
        if (request.photoUploadId() != null) {
            throw PostViewMapper.invalid("photoUploadId", "a record post cannot have a photo");
        }
        if (request.gymId() != null) {
            throw PostViewMapper.invalid("gymId", "a record post is at its lift's gym");
        }
        PostAudience audience = audience(userId, request.audience(), true);
        LiftSummary lift = lifts.owned(userId, request.liftId());
        queries.lockRecordPost(lift.id());
        if (posts.existsByLiftId(lift.id())) {
            throw new ApiException(ErrorCode.CONFLICT, "This lift has already been posted.");
        }
        rateLimiter.consume(postsPerDay, userId.toString());
        RankChange ranks = leaderboards.rankChange(userId, lift.gymId(), lift.liftType(), lift.tier(), lift.id());
        return Post.record(Ids.newId(clock), userId, lift.id(), lift.gymId(), caption, ranks.oldRank(),
                ranks.newRank(), audience, now);
    }

    /** Settles who a post is for; see the class comment. */
    private PostAudience audience(UUID userId, PostAudience asked, boolean hasGym) {
        boolean mayPostForEveryone = profiles.canPostForEveryone(userId);
        if (asked == null) {
            return mayPostForEveryone && hasGym ? PostAudience.PUBLIC : PostAudience.FOLLOWERS;
        }
        if (asked == PostAudience.PUBLIC && !mayPostForEveryone) {
            throw PostViewMapper.invalid("audience",
                    "your profile is followers-only, so your posts are for your followers");
        }
        if (asked == PostAudience.PUBLIC && !hasGym) {
            throw PostViewMapper.invalid("gymId", "choose a gym, so lifters nearby can see the post");
        }
        return asked;
    }

    /** Checks a text post and, if it has a photo, finishes the upload. Returns the photo's key or null. */
    private String textPostPhoto(UUID userId, NewPost request, String body) {
        if (body == null && request.photoUploadId() == null) {
            throw PostViewMapper.invalid("body", "write something or add a photo");
        }
        if (request.gymId() != null) {
            gyms.get(request.gymId());
        }
        rateLimiter.consume(postsPerDay, userId.toString());
        // Last, so a failed check above never uses up the upload.
        return request.photoUploadId() == null ? null : uploads.finishPostPhoto(userId, request.photoUploadId());
    }

    /**
     * Returns one post, if the caller may see it.
     *
     * @param viewerId the caller
     * @param postId the post
     * @return the post
     * @throws ApiException {@code NOT_FOUND} if it does not exist or the caller may not see it
     */
    @Transactional(readOnly = true)
    public PostView get(UUID viewerId, UUID postId) {
        return queries.post(viewerId, postId).map(p -> mapper.view(p, viewerId)).orElseThrow(PostService::noSuchPost);
    }

    /**
     * Lists a user's posts, newest first, if the caller may see their activity.
     *
     * @param viewerId the caller
     * @param username whose posts
     * @param cursor where the previous page ended, or {@code null}
     * @param limit posts per page, or {@code null} for the default
     * @return one page
     * @throws ApiException {@code NOT_FOUND} for an unknown or blocked user; {@code FORBIDDEN} for a
     *     followers-only profile the caller does not follow; {@code VALIDATION_FAILED} for a bad
     *     cursor or limit
     */
    @Transactional(readOnly = true)
    public PostPage byUser(UUID viewerId, String username, String cursor, Integer limit) {
        ActivityAccess access = profiles.activityAccess(viewerId, username);
        if (!access.visible()) {
            throw new ApiException(ErrorCode.FORBIDDEN, "This profile is private.");
        }
        return mapper.page(viewerId, "up", cursor, limit,
                (after, rows) -> queries.byAuthor(viewerId, access.userId(), after, rows));
    }

    /**
     * Deletes one of the caller's posts, with its likes and comments. Its photo is deleted after the
     * change commits.
     *
     * @param userId the caller
     * @param postId the post
     * @throws ApiException {@code NOT_FOUND} if there is no such post or it is someone else's; the
     *     two cases look the same
     */
    @Transactional
    public void delete(UUID userId, UUID postId) {
        Post post = posts.findByIdAndUserId(postId, userId).orElseThrow(PostService::noSuchPost);
        posts.delete(post);
        posts.flush();
        post.photoKey().ifPresent(uploads::deleteMediaAfterCommit);
    }

    static ApiException noSuchPost() {
        return new ApiException(ErrorCode.NOT_FOUND, "Post not found.");
    }
}
