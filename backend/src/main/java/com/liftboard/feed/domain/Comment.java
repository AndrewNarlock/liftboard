package com.liftboard.feed.domain;

import com.liftboard.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A comment on a post, one level deep (docs/PLAN.md section 5.5). It can be deleted by its author
 * or by the post's author, and goes with the post.
 */
@Entity
@Table(name = "comments")
public class Comment extends BaseEntity {

    /** Longest comment, in characters. */
    public static final int MAX_BODY = 1000;

    @Column(name = "post_id", nullable = false, updatable = false)
    private UUID postId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "body", nullable = false, updatable = false)
    private String body;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** For JPA only. */
    protected Comment() {
    }

    /**
     * Makes a comment.
     *
     * @param id the new id
     * @param postId the post
     * @param userId the author
     * @param body the cleaned text
     * @param now the current time
     * @throws IllegalArgumentException if the text is missing or longer than {@value #MAX_BODY}
     */
    public Comment(UUID id, UUID postId, UUID userId, String body, Instant now) {
        super(id);
        this.postId = Objects.requireNonNull(postId, "postId");
        this.userId = Objects.requireNonNull(userId, "userId");
        if (body == null || body.isEmpty() || body.length() > MAX_BODY) {
            throw new IllegalArgumentException("body must be 1 to " + MAX_BODY + " characters");
        }
        this.body = body;
        this.createdAt = Objects.requireNonNull(now, "now");
    }

    /** @return the post */
    public UUID postId() {
        return postId;
    }

    /** @return the author */
    public UUID userId() {
        return userId;
    }

    /** @return the text */
    public String body() {
        return body;
    }

    /** @return when it was written */
    public Instant createdAt() {
        return createdAt;
    }
}
