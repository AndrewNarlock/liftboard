package com.liftboard.feed.domain;

import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A post with everything a feed row shows, read in one query: author, gym, lift and whether the
 * viewer liked it (docs/PLAN.md section 6.5). Holds storage keys; the service turns them into
 * signed URLs.
 *
 * @param id the post
 * @param kind record or text
 * @param authorId the author
 * @param authorUsername the author's username
 * @param authorDisplayName the author's display name, or {@code null}
 * @param authorAvatarKey the author's avatar key, or {@code null}
 * @param body the body or caption, or {@code null}
 * @param photoKey the photo's key, or {@code null}
 * @param gymId the gym, or {@code null}
 * @param gymName the gym's name, or {@code null}
 * @param audience who the post is for
 * @param record the lift of a record post, or {@code null}
 * @param likeCount likes
 * @param commentCount comments
 * @param likedByMe whether the viewer liked it
 * @param createdAt when it was posted
 */
public record FeedPost(UUID id, PostKind kind, UUID authorId, String authorUsername, String authorDisplayName,
        String authorAvatarKey, String body, String photoKey, UUID gymId, String gymName, PostAudience audience,
        RecordDetails record, int likeCount, int commentCount, boolean likedByMe, Instant createdAt) {

    /** Checks the required values. */
    public FeedPost {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(audience, "audience");
        Objects.requireNonNull(authorId, "authorId");
        Objects.requireNonNull(authorUsername, "authorUsername");
        Objects.requireNonNull(createdAt, "createdAt");
    }

    /**
     * The lift behind a record post and the rank it reached.
     *
     * @param liftId the lift
     * @param liftType which lift
     * @param weightKg the weight lifted
     * @param reps the reps
     * @param e1rmKg the estimated one-rep max
     * @param tier the board the lift is on
     * @param oldRank the author's rank before it, or {@code null}
     * @param newRank the author's rank with it, or {@code null}
     */
    public record RecordDetails(UUID liftId, LiftType liftType, BigDecimal weightKg, int reps, BigDecimal e1rmKg,
            VerificationStatus tier, Integer oldRank, Integer newRank) {
    }
}
