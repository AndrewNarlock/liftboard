package com.liftboard.feed.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A comment with its author, read in one query.
 *
 * @param id the comment
 * @param postId the post
 * @param postAuthorId the post's author, who may delete any comment on it
 * @param authorId the comment's author
 * @param authorUsername their username
 * @param authorDisplayName their display name, or {@code null}
 * @param authorAvatarKey their avatar key, or {@code null}
 * @param body the text
 * @param createdAt when it was written
 */
public record CommentRow(UUID id, UUID postId, UUID postAuthorId, UUID authorId, String authorUsername,
        String authorDisplayName, String authorAvatarKey, String body, Instant createdAt) {

    /** Checks the required values. */
    public CommentRow {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(authorId, "authorId");
        Objects.requireNonNull(authorUsername, "authorUsername");
        Objects.requireNonNull(body, "body");
        Objects.requireNonNull(createdAt, "createdAt");
    }
}
