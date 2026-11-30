package com.liftboard.feed.repository;

import com.liftboard.feed.domain.Comment;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Database access for single comments. Lists are read by {@link FeedQueries}. */
public interface CommentRepository extends JpaRepository<Comment, UUID> {
}
