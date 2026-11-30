package com.liftboard.feed.api;

import com.liftboard.feed.domain.PostAudience;
import com.liftboard.feed.domain.PostKind;
import com.liftboard.feed.service.FeedViews.Author;
import com.liftboard.feed.service.FeedViews.CommentPage;
import com.liftboard.feed.service.FeedViews.CommentView;
import com.liftboard.feed.service.FeedViews.PostGym;
import com.liftboard.feed.service.FeedViews.PostPage;
import com.liftboard.feed.service.FeedViews.PostView;
import com.liftboard.feed.service.FeedViews.RecordView;
import com.liftboard.feed.service.FeedViews.SuggestionView;
import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** What the feed endpoints return. No user ids: people are named by username. */
public final class FeedResponses {

    private FeedResponses() {
    }

    /**
     * Someone as a post or comment shows them.
     *
     * @param username the username, which opens their profile
     * @param displayName the display name
     * @param avatarUrl a short-lived signed URL of the avatar; may be relative to the API base URL
     */
    @Schema(name = "PostAuthor")
    public record AuthorResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String username,
            String displayName,
            String avatarUrl) {

        static AuthorResponse from(Author a) {
            return new AuthorResponse(a.username(), a.displayName(), a.avatarUrl());
        }
    }

    /**
     * The gym a post is about.
     *
     * @param id the gym
     * @param name its name
     */
    @Schema(name = "PostGym")
    public record PostGymResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name) {

        static PostGymResponse from(PostGym g) {
            return g == null ? null : new PostGymResponse(g.id(), g.name());
        }
    }

    /**
     * The lift behind a record post, and where it put its lifter on the gym's all-time board when it
     * was posted.
     *
     * @param liftId the lift
     * @param liftType which lift
     * @param weightKg the weight lifted
     * @param reps the reps
     * @param e1rmKg the estimated one-rep max
     * @param tier the board the lift is on
     * @param oldRank the rank before this lift; absent if it was the lifter's first there
     * @param newRank the rank with it; absent if the lifter is hidden from boards
     */
    @Schema(name = "PostRecord")
    public record RecordResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID liftId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LiftType liftType,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal weightKg,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int reps,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal e1rmKg,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) VerificationStatus tier,
            Integer oldRank,
            Integer newRank) {

        static RecordResponse from(RecordView r) {
            return r == null ? null : new RecordResponse(r.liftId(), r.liftType(), r.weightKg(), r.reps(), r.e1rmKg(),
                    r.tier(), r.oldRank(), r.newRank());
        }
    }

    /**
     * A post.
     *
     * @param id the post
     * @param kind record or text
     * @param author who posted it
     * @param body the text or caption
     * @param photoUrl a short-lived signed URL of the photo; may be relative to the API base URL
     * @param gym the gym it is about
     * @param audience everyone (it shows on Nearby) or only the author's followers
     * @param record the lift of a record post
     * @param likeCount likes
     * @param commentCount comments
     * @param likedByMe whether I liked it
     * @param isMine whether I posted it
     * @param createdAt when it was posted
     */
    @Schema(name = "Post")
    public record PostResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) PostKind kind,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) AuthorResponse author,
            String body,
            String photoUrl,
            PostGymResponse gym,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) PostAudience audience,
            RecordResponse record,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int likeCount,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int commentCount,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean likedByMe,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean isMine,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant createdAt) {

        static PostResponse from(PostView p) {
            return new PostResponse(p.id(), p.kind(), AuthorResponse.from(p.author()), p.body(), p.photoUrl(),
                    PostGymResponse.from(p.gym()), p.audience(), RecordResponse.from(p.record()), p.likeCount(),
                    p.commentCount(), p.likedByMe(), p.isMine(), p.createdAt());
        }
    }

    /**
     * One page of posts.
     *
     * @param posts newest first
     * @param nextCursor pass as {@code cursor} for the next page; absent on the last page
     */
    @Schema(name = "PostPage")
    public record PostPageResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<PostResponse> posts,
            String nextCursor) {

        static PostPageResponse from(PostPage page) {
            return new PostPageResponse(page.posts().stream().map(PostResponse::from).toList(), page.nextCursor());
        }
    }

    /**
     * A comment.
     *
     * @param id the comment
     * @param author who wrote it
     * @param body the text
     * @param canDelete whether I may delete it (I wrote it, or it is on my post)
     * @param createdAt when it was written
     */
    @Schema(name = "Comment")
    public record CommentResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) AuthorResponse author,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String body,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canDelete,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant createdAt) {

        static CommentResponse from(CommentView c) {
            return new CommentResponse(c.id(), AuthorResponse.from(c.author()), c.body(), c.canDelete(), c.createdAt());
        }
    }

    /**
     * One page of comments.
     *
     * @param comments oldest first
     * @param nextCursor pass as {@code cursor} for the next page; absent on the last page
     */
    @Schema(name = "CommentPage")
    public record CommentPageResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<CommentResponse> comments,
            String nextCursor) {

        static CommentPageResponse from(CommentPage page) {
            return new CommentPageResponse(page.comments().stream().map(CommentResponse::from).toList(),
                    page.nextCursor());
        }
    }

    /**
     * A lifter suggested to follow.
     *
     * @param lifter who
     * @param liftsAtYourGyms how many lifts they logged at gyms where I have lifted
     */
    @Schema(name = "FollowSuggestion")
    public record SuggestionResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) AuthorResponse lifter,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long liftsAtYourGyms) {

        static SuggestionResponse from(SuggestionView s) {
            return new SuggestionResponse(AuthorResponse.from(s.author()), s.liftsAtYourGyms());
        }
    }

    /**
     * Lifters suggested to follow.
     *
     * @param suggestions most lifts at my gyms first, at most 20
     */
    @Schema(name = "FollowSuggestions")
    public record SuggestionsResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<SuggestionResponse> suggestions) {

        static SuggestionsResponse from(List<SuggestionView> list) {
            return new SuggestionsResponse(list.stream().map(SuggestionResponse::from).toList());
        }
    }
}
