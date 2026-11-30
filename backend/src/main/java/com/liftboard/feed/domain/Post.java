package com.liftboard.feed.domain;

import com.liftboard.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A post in the feed (docs/PLAN.md section 5.5): a record post made from one of the author's lifts,
 * or a text post with a body, a photo or both. Its audience is everyone or only the author's
 * followers (docs/adr/0014); a post for everyone names a gym, which places it on the Nearby tab.
 *
 * <p>A post never changes after it is made; it can only be deleted, which deletes its likes and
 * comments. Its like and comment counts live in the table but are not mapped here: the outbox
 * recounts them (docs/adr/0013), and an entity save must never overwrite them.
 */
@Entity
@Table(name = "posts")
public class Post extends BaseEntity {

    /** Longest body, in characters. */
    public static final int MAX_BODY = 1000;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, updatable = false)
    private PostKind kind;

    @Column(name = "lift_id", updatable = false)
    private UUID liftId;

    @Column(name = "gym_id", updatable = false)
    private UUID gymId;

    @Enumerated(EnumType.STRING)
    @Column(name = "audience", nullable = false, updatable = false)
    private PostAudience audience;

    @Column(name = "body", updatable = false)
    private String body;

    @Column(name = "photo_key", updatable = false)
    private String photoKey;

    @Column(name = "old_rank", updatable = false)
    private Integer oldRank;

    @Column(name = "new_rank", updatable = false)
    private Integer newRank;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** For JPA only. */
    protected Post() {
    }

    private Post(UUID id, UUID userId, PostKind kind, UUID liftId, UUID gymId, PostAudience audience, String body,
            String photoKey, Integer oldRank, Integer newRank, Instant createdAt) {
        super(id);
        this.userId = Objects.requireNonNull(userId, "userId");
        this.kind = kind;
        this.liftId = liftId;
        this.gymId = gymId;
        this.audience = Objects.requireNonNull(audience, "audience");
        if (audience == PostAudience.PUBLIC && gymId == null) {
            throw new IllegalArgumentException("a post for everyone needs a gym");
        }
        this.body = checkBody(body);
        this.photoKey = photoKey;
        this.oldRank = checkRank(oldRank);
        this.newRank = checkRank(newRank);
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    }

    /**
     * Makes a record post from one of the author's lifts. The ranks are a snapshot, so the post
     * reads the same however the board moves later.
     *
     * @param id the new id
     * @param userId the author, who owns the lift
     * @param liftId the lift
     * @param gymId the lift's gym
     * @param caption an optional cleaned caption, or {@code null}
     * @param oldRank the author's rank on the gym's board without this lift, or {@code null}
     * @param newRank their rank with it, or {@code null}
     * @param audience who the post is for
     * @param now the current time
     * @return the new, unsaved post
     * @throws IllegalArgumentException if the caption is too long or a rank is below 1
     */
    public static Post record(UUID id, UUID userId, UUID liftId, UUID gymId, String caption, Integer oldRank,
            Integer newRank, PostAudience audience, Instant now) {
        return new Post(id, userId, PostKind.RECORD, Objects.requireNonNull(liftId, "liftId"),
                Objects.requireNonNull(gymId, "gymId"), audience, caption, null, oldRank, newRank, now);
    }

    /**
     * Makes a text post. It needs a body, a photo, or both.
     *
     * @param id the new id
     * @param userId the author
     * @param body the cleaned body, or {@code null}
     * @param photoKey the re-encoded photo's storage key, or {@code null}
     * @param gymId a gym the post is about, or {@code null}; required for a post for everyone
     * @param audience who the post is for
     * @param now the current time
     * @return the new, unsaved post
     * @throws IllegalArgumentException if it has neither body nor photo, the body is too long, or it is
     *     for everyone without a gym
     */
    public static Post text(UUID id, UUID userId, String body, String photoKey, UUID gymId, PostAudience audience,
            Instant now) {
        if (body == null && photoKey == null) {
            throw new IllegalArgumentException("body or photo is required");
        }
        return new Post(id, userId, PostKind.TEXT, null, gymId, audience, body, photoKey, null, null, now);
    }

    /**
     * Checks a body's length.
     *
     * @param body the cleaned body, or {@code null}
     * @return the body
     * @throws IllegalArgumentException if it is empty or longer than {@value #MAX_BODY} characters
     */
    public static String checkBody(String body) {
        if (body != null && (body.isEmpty() || body.length() > MAX_BODY)) {
            throw new IllegalArgumentException("body must be 1 to " + MAX_BODY + " characters");
        }
        return body;
    }

    private static Integer checkRank(Integer rank) {
        if (rank != null && rank < 1) {
            throw new IllegalArgumentException("rank must be at least 1");
        }
        return rank;
    }

    /** @return the author */
    public UUID userId() {
        return userId;
    }

    /** @return record or text */
    public PostKind kind() {
        return kind;
    }

    /** @return the lift of a record post */
    public Optional<UUID> liftId() {
        return Optional.ofNullable(liftId);
    }

    /** @return the gym the post is about */
    public Optional<UUID> gymId() {
        return Optional.ofNullable(gymId);
    }

    /** @return who the post is for */
    public PostAudience audience() {
        return audience;
    }

    /** @return the body or caption */
    public Optional<String> body() {
        return Optional.ofNullable(body);
    }

    /** @return the photo's storage key */
    public Optional<String> photoKey() {
        return Optional.ofNullable(photoKey);
    }

    /** @return when it was posted */
    public Instant createdAt() {
        return createdAt;
    }
}
