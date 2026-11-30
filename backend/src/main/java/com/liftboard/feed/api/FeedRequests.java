package com.liftboard.feed.api;

import com.liftboard.feed.domain.PostAudience;
import com.liftboard.feed.service.FeedViews.NewPost;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Request bodies of the feed endpoints. Unknown fields are rejected. */
public final class FeedRequests {

    private FeedRequests() {
    }

    /**
     * A new post. With {@code liftId} it is a record post of that lift (it may have a caption, but no
     * photo or gym). Without, it is a text post and needs a body, a photo, or both.
     *
     * <p>{@code audience} is who sees it: {@code PUBLIC} shows it to everyone, on the Nearby tab around
     * its gym, so a public text post needs {@code gymId}; {@code FOLLOWERS} shows it only to the
     * author's followers. A followers-only profile can only make followers-only posts. Without
     * {@code audience}, a post with a gym by a public profile is public, and any other is
     * followers-only.
     *
     * @param body the text or caption, up to 1,000 characters
     * @param liftId one of your lifts, to post it as a record post
     * @param photoUploadId a finished upload with purpose {@code POST_PHOTO}; text posts only
     * @param gymId the gym the post is about; text posts only, and required for a public one
     * @param audience everyone (Nearby) or followers only
     */
    @Schema(name = "CreatePostRequest")
    public record CreatePostRequest(
            @Size(max = 4000) String body,
            UUID liftId,
            UUID photoUploadId,
            UUID gymId,
            PostAudience audience) {

        NewPost toNewPost() {
            return new NewPost(body, liftId, photoUploadId, gymId, audience);
        }
    }

    /**
     * A new comment.
     *
     * @param body the text, 1 to 1,000 characters
     */
    @Schema(name = "CreateCommentRequest")
    public record CreateCommentRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull @Size(max = 4000) String body) {
    }
}
