package com.liftboard.feed.repository;

import com.liftboard.feed.domain.Post;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Database access for single posts. Lists are read by {@link FeedQueries}. */
public interface PostRepository extends JpaRepository<Post, UUID> {

    /**
     * Finds a post by id, only if it belongs to the given author.
     *
     * @param id the post
     * @param userId the author
     * @return the post, or empty if missing or someone else's
     */
    Optional<Post> findByIdAndUserId(UUID id, UUID userId);

    /**
     * Checks whether a lift already has its record post.
     *
     * @param liftId the lift
     * @return {@code true} if it does
     */
    boolean existsByLiftId(UUID liftId);
}
