package com.liftboard.feed.service;

import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.error.FieldViolation;
import com.liftboard.common.pagination.KeysetCursor;
import com.liftboard.feed.domain.FeedPost;
import com.liftboard.feed.domain.FeedPost.RecordDetails;
import com.liftboard.feed.service.FeedViews.Author;
import com.liftboard.feed.service.FeedViews.PostGym;
import com.liftboard.feed.service.FeedViews.PostPage;
import com.liftboard.feed.service.FeedViews.PostView;
import com.liftboard.feed.service.FeedViews.RecordView;
import com.liftboard.media.service.MediaUrls;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import org.springframework.stereotype.Component;

/**
 * Turns post rows into what the API returns, and runs the shared paging steps (limit, cursor, one
 * extra row to see whether there is a next page). Signing URLs makes no database calls.
 */
@Component
class PostViewMapper {

    private final MediaUrls mediaUrls;
    private final FeedProperties properties;

    PostViewMapper(MediaUrls mediaUrls, FeedProperties properties) {
        this.mediaUrls = mediaUrls;
        this.properties = properties;
    }

    PostView view(FeedPost p, UUID viewerId) {
        RecordDetails r = p.record();
        return new PostView(p.id(), p.kind(), author(p.authorUsername(), p.authorDisplayName(), p.authorAvatarKey()),
                p.body(), mediaUrls.signedUrl(p.photoKey()),
                p.gymId() == null ? null : new PostGym(p.gymId(), p.gymName()), p.audience(),
                r == null ? null : new RecordView(r.liftId(), r.liftType(), r.weightKg(), r.reps(), r.e1rmKg(),
                        r.tier(), r.oldRank(), r.newRank()),
                p.likeCount(), p.commentCount(), p.likedByMe(), p.authorId().equals(viewerId), p.createdAt());
    }

    Author author(String username, String displayName, String avatarKey) {
        return new Author(username, displayName, mediaUrls.signedUrl(avatarKey));
    }

    /**
     * Reads one page of posts.
     *
     * @param viewerId the viewer
     * @param kind the list's cursor kind
     * @param cursor the encoded cursor, or {@code null}
     * @param limit the requested page size, or {@code null}
     * @param load reads up to the given number of rows after the cursor
     * @return the page
     */
    PostPage page(UUID viewerId, String kind, String cursor, Integer limit,
            BiFunction<KeysetCursor, Integer, List<FeedPost>> load) {
        int rows = limit(limit);
        List<FeedPost> found = load.apply(cursor(kind, cursor), rows + 1);
        boolean more = found.size() > rows;
        List<FeedPost> posts = more ? found.subList(0, rows) : found;
        String next = more ? new KeysetCursor(kind, posts.getLast().createdAt(), posts.getLast().id()).encode() : null;
        return new PostPage(posts.stream().map(p -> view(p, viewerId)).toList(), next);
    }

    int limit(Integer requested) {
        int rows = requested == null ? properties.pageSize() : requested;
        if (rows < 1 || rows > properties.maxPageSize()) {
            throw invalid("limit", "must be between 1 and " + properties.maxPageSize());
        }
        return rows;
    }

    static KeysetCursor cursor(String kind, String encoded) {
        try {
            return KeysetCursor.decodeOptional(kind, encoded);
        } catch (IllegalArgumentException e) {
            throw invalid("cursor", "is not valid");
        }
    }

    static ApiException invalid(String field, String message) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, "The request was not accepted.",
                List.of(new FieldViolation(field, message)), null);
    }
}
