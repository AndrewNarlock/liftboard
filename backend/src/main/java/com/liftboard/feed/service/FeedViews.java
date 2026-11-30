package com.liftboard.feed.service;

import com.liftboard.feed.domain.PostAudience;
import com.liftboard.feed.domain.PostKind;
import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * What the feed services return. Signed URLs instead of storage keys, and no user ids: people are
 * identified by username, as everywhere else in the API.
 */
public final class FeedViews {

    private FeedViews() {
    }

    /**
     * Someone as a post or comment shows them.
     *
     * @param username the username
     * @param displayName the display name, or {@code null}
     * @param avatarUrl a signed avatar URL, or {@code null}
     */
    public record Author(String username, String displayName, String avatarUrl) {
    }

    /**
     * The gym a post is about.
     *
     * @param id the gym
     * @param name its name
     */
    public record PostGym(UUID id, String name) {
    }

    /**
     * The lift behind a record post.
     *
     * @param liftId the lift
     * @param liftType which lift
     * @param weightKg the weight lifted
     * @param reps the reps
     * @param e1rmKg the estimated one-rep max
     * @param tier the board it is on
     * @param oldRank the author's rank at the gym before it, or {@code null} if it was their first there
     * @param newRank their rank with it, or {@code null} if they are hidden from boards
     */
    public record RecordView(UUID liftId, LiftType liftType, BigDecimal weightKg, int reps, BigDecimal e1rmKg,
            VerificationStatus tier, Integer oldRank, Integer newRank) {
    }

    /**
     * A post as the viewer sees it.
     *
     * @param id the post
     * @param kind record or text
     * @param author who posted it
     * @param body the body or caption, or {@code null}
     * @param photoUrl a signed photo URL, or {@code null}
     * @param gym the gym, or {@code null}
     * @param audience who the post is for
     * @param record the lift of a record post, or {@code null}
     * @param likeCount likes
     * @param commentCount comments
     * @param likedByMe whether the viewer liked it
     * @param isMine whether the viewer wrote it
     * @param createdAt when it was posted
     */
    public record PostView(UUID id, PostKind kind, Author author, String body, String photoUrl, PostGym gym,
            PostAudience audience, RecordView record, int likeCount, int commentCount, boolean likedByMe,
            boolean isMine, Instant createdAt) {
    }

    /**
     * One page of posts.
     *
     * @param posts newest first
     * @param nextCursor where the next page starts, or {@code null} on the last page
     */
    public record PostPage(List<PostView> posts, String nextCursor) {

        /** Copies the list. */
        public PostPage {
            posts = List.copyOf(posts);
        }
    }

    /**
     * A comment as the viewer sees it.
     *
     * @param id the comment
     * @param author who wrote it
     * @param body the text
     * @param canDelete whether the viewer may delete it (its author or the post's author)
     * @param createdAt when it was written
     */
    public record CommentView(UUID id, Author author, String body, boolean canDelete, Instant createdAt) {
    }

    /**
     * One page of comments.
     *
     * @param comments oldest first
     * @param nextCursor where the next page starts, or {@code null} on the last page
     */
    public record CommentPage(List<CommentView> comments, String nextCursor) {

        /** Copies the list. */
        public CommentPage {
            comments = List.copyOf(comments);
        }
    }

    /**
     * A new post, as the caller asked for it. Checked by {@link PostService}.
     *
     * @param body the body or caption, or {@code null}
     * @param liftId one of the caller's lifts, for a record post; {@code null} for a text post
     * @param photoUploadId a finished photo upload, or {@code null}; text posts only
     * @param gymId a gym the post is about, or {@code null}; text posts only (a record post's gym is its lift's)
     * @param audience who the post is for, or {@code null} for the default (see {@link PostService})
     */
    public record NewPost(String body, UUID liftId, UUID photoUploadId, UUID gymId, PostAudience audience) {
    }

    /**
     * A lifter suggested to follow.
     *
     * @param author the lifter
     * @param liftsAtYourGyms how many lifts they logged at gyms where the viewer has lifted
     */
    public record SuggestionView(Author author, long liftsAtYourGyms) {
    }
}
